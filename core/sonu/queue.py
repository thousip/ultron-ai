"""Persistent task queue with leases, heartbeats, retries with backoff, idempotency, dead letters and checkpoints.

Lifecycle of a subtask:

    blocked --(all dependencies succeeded)--> queued --lease()--> leased --complete()--> succeeded
                                                ^                    |
                                                |   fail(retryable) / lease expired, attempts left
                                                +--------------------+
                                                                     | no attempts left / not retryable
                                                                     v
                                                                    dead  (+ dead_letters row)

Fencing: complete/fail/heartbeat/checkpoint only work for the worker that holds the lease, so a worker that was
presumed dead (lease expired, work re-leased elsewhere) can't overwrite the newer worker's result.
"""
from __future__ import annotations

import json
import random
import sqlite3
import time
import uuid
from dataclasses import dataclass

from . import db
from .security import REDACTOR

BACKOFF_BASE_S = 2.0
BACKOFF_CAP_S = 300.0


def backoff(attempts: int, base: float = BACKOFF_BASE_S, cap: float = BACKOFF_CAP_S, rng=random.random) -> float:
    """Exponential backoff with up to 25 % jitter: 2, 4, 8 ... seconds, at most `cap`."""
    delay = min(cap, base * (2 ** max(0, attempts - 1)))
    return delay * (1 + 0.25 * rng())


@dataclass
class Subtask:
    id: str
    task_id: str
    project_id: str
    seq: int
    kind: str
    agent: str
    title: str
    input: dict
    status: str
    attempts: int
    max_attempts: int
    timeout_s: float
    lease_owner: str | None
    lease_expires_at: float | None
    result: dict | None
    error: str | None

    @staticmethod
    def of(r: sqlite3.Row) -> "Subtask":
        return Subtask(r["id"], r["task_id"], r["project_id"], r["seq"], r["kind"], r["agent"], r["title"],
                       json.loads(r["input_json"]), r["status"], r["attempts"], r["max_attempts"], r["timeout_s"],
                       r["lease_owner"], r["lease_expires_at"],
                       json.loads(r["result_json"]) if r["result_json"] else None, r["error"])


class LeaseLost(Exception):
    """The worker no longer owns this subtask (its lease expired and it was given to someone else)."""


class TaskQueue:
    def __init__(self, conn: sqlite3.Connection, clock=time.time):
        self.conn = conn
        self.clock = clock

    # ------------------------------------------------------------------ enqueue

    def enqueue(self, *, task_id: str, project_id: str, kind: str, agent: str, title: str, input: dict,
                idempotency_key: str, depends_on: list[str] | None = None, max_attempts: int = 3,
                timeout_s: float = 120, priority: int = 5) -> tuple[str, bool]:
        """Adds a subtask. Returns (id, created). An existing idempotency key returns the existing subtask instead
        of creating a duplicate."""
        now = self.clock()
        with db.tx(self.conn):
            existing = self.conn.execute("SELECT id FROM subtasks WHERE idempotency_key=?", (idempotency_key,)).fetchone()
            if existing:
                return existing["id"], False
            deps = depends_on or []
            open_deps = 0
            for d in deps:
                r = self.conn.execute("SELECT status FROM subtasks WHERE id=? AND task_id=?", (d, task_id)).fetchone()
                if r is None:
                    raise ValueError(f"dependency {d} is not a subtask of this task")
                if r["status"] != "succeeded":
                    open_deps += 1
            seq = self.conn.execute("SELECT COALESCE(MAX(seq), 0) + 1 s FROM subtasks WHERE task_id=?",
                                    (task_id,)).fetchone()["s"]
            sid = uuid.uuid4().hex[:12]
            self.conn.execute(
                "INSERT INTO subtasks(id, task_id, project_id, seq, kind, agent, title, input_json, status, priority,"
                " max_attempts, timeout_s, idempotency_key, created_at, updated_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                (sid, task_id, project_id, seq, kind, agent, title[:200], json.dumps(input), "blocked" if open_deps else
                 "queued", priority, max_attempts, timeout_s, idempotency_key, now, now))
            for d in deps:
                self.conn.execute("INSERT INTO subtask_deps(subtask_id, depends_on) VALUES (?,?)", (sid, d))
        return sid, True

    # ------------------------------------------------------------------ leasing

    def lease(self, worker_id: str, lease_s: float = 60, agents: list[str] | None = None) -> Subtask | None:
        """Atomically takes the most urgent ready subtask. BEGIN IMMEDIATE makes this safe across processes."""
        now = self.clock()
        agent_q, params = "", [now]
        if agents:
            agent_q = f" AND agent IN ({','.join('?' * len(agents))})"
            params += agents
        with db.tx(self.conn):
            r = self.conn.execute(
                f"SELECT id, timeout_s FROM subtasks WHERE status='queued' AND not_before <= ?{agent_q}"
                " ORDER BY priority ASC, created_at ASC, seq ASC LIMIT 1", params).fetchone()
            if not r:
                return None
            self.conn.execute(
                "UPDATE subtasks SET status='leased', lease_owner=?, lease_expires_at=?, heartbeat_at=?,"
                " attempts=attempts+1, updated_at=? WHERE id=? AND status='queued'",
                (worker_id, now + lease_s, now, now, r["id"]))
            return self.get(r["id"])

    def heartbeat(self, subtask_id: str, worker_id: str, lease_s: float = 60) -> None:
        now = self.clock()
        with db.tx(self.conn):
            n = self.conn.execute(
                "UPDATE subtasks SET heartbeat_at=?, lease_expires_at=?, updated_at=? WHERE id=? AND status='leased'"
                " AND lease_owner=?", (now, now + lease_s, now, subtask_id, worker_id)).rowcount
        if n == 0:
            raise LeaseLost(subtask_id)

    # ------------------------------------------------------------------ results

    def complete(self, subtask_id: str, worker_id: str, result: dict) -> list[str]:
        """Marks success (only for the lease holder) and unblocks dependents. Returns the subtasks it unblocked."""
        now = self.clock()
        with db.tx(self.conn):
            n = self.conn.execute(
                "UPDATE subtasks SET status='succeeded', result_json=?, error=NULL, lease_owner=NULL,"
                " lease_expires_at=NULL, finished_at=?, updated_at=? WHERE id=? AND status='leased' AND lease_owner=?",
                (json.dumps(REDACTOR.obj(result), default=str), now, now, subtask_id, worker_id)).rowcount
            if n == 0:
                raise LeaseLost(subtask_id)
            return self._unblock(subtask_id, now)

    def _unblock(self, subtask_id: str, now: float) -> list[str]:
        ready = []
        for r in self.conn.execute(
                "SELECT s.id FROM subtasks s JOIN subtask_deps d ON d.subtask_id = s.id"
                " WHERE d.depends_on=? AND s.status='blocked'", (subtask_id,)).fetchall():
            pending = self.conn.execute(
                "SELECT COUNT(*) c FROM subtask_deps d JOIN subtasks p ON p.id = d.depends_on"
                " WHERE d.subtask_id=? AND p.status <> 'succeeded'", (r["id"],)).fetchone()["c"]
            if pending == 0:
                self.conn.execute("UPDATE subtasks SET status='queued', updated_at=? WHERE id=?", (now, r["id"]))
                ready.append(r["id"])
        return ready

    def fail(self, subtask_id: str, worker_id: str | None, error: str, retryable: bool = True,
             recovery_kind: str = "retry_scheduled") -> str:
        """Records a failure. Retries with backoff while attempts remain; otherwise dead-letters it.
        worker_id None = the recovery sweeper (no lease check). Returns the new status."""
        now = self.clock()
        error = REDACTOR(error)[:2000]
        with db.tx(self.conn):
            r = self.conn.execute("SELECT * FROM subtasks WHERE id=?", (subtask_id,)).fetchone()
            if r is None or r["status"] != "leased" or (worker_id is not None and r["lease_owner"] != worker_id):
                raise LeaseLost(subtask_id)
            if retryable and r["attempts"] < r["max_attempts"]:
                delay = backoff(r["attempts"])
                self.conn.execute(
                    "UPDATE subtasks SET status='queued', lease_owner=NULL, lease_expires_at=NULL, error=?,"
                    " not_before=?, updated_at=? WHERE id=?", (error, now + delay, now, subtask_id))
                self._recovery(recovery_kind, subtask_id, f"attempt {r['attempts']} failed: {error[:300]}; "
                               f"retry in {delay:.1f}s", now)
                return "queued"
            self.conn.execute(
                "UPDATE subtasks SET status='dead', lease_owner=NULL, lease_expires_at=NULL, error=?, finished_at=?,"
                " updated_at=? WHERE id=?", (error, now, now, subtask_id))
            self.conn.execute(
                "INSERT INTO dead_letters(subtask_id, reason, attempts, created_at) VALUES (?,?,?,?)"
                " ON CONFLICT(subtask_id) DO UPDATE SET reason=excluded.reason, attempts=excluded.attempts,"
                " created_at=excluded.created_at, requeued_at=NULL",
                (subtask_id, error, r["attempts"], now))
            self._recovery("dead_lettered", subtask_id, f"after {r['attempts']} attempt(s): {error[:300]}", now)
            return "dead"

    def _recovery(self, kind: str, subtask_id: str | None, detail: str, now: float, session_id: str | None = None):
        self.conn.execute("INSERT INTO recovery_events(ts, kind, subtask_id, session_id, detail) VALUES (?,?,?,?,?)",
                          (now, kind, subtask_id, session_id, detail[:1000]))

    # ------------------------------------------------------------------ recovery

    def recover_expired(self) -> list[tuple[str, str]]:
        """Leases whose holder stopped heart-beating are released: retried, or dead-lettered if out of attempts."""
        now = self.clock()
        out = []
        for r in self.conn.execute("SELECT id, lease_owner FROM subtasks WHERE status='leased' AND lease_expires_at < ?",
                                   (now,)).fetchall():
            try:
                status = self.fail(r["id"], None, f"lease expired (worker {r['lease_owner']} stopped responding)",
                                   retryable=True, recovery_kind="lease_expired")
                out.append((r["id"], status))
            except LeaseLost:
                pass  # completed concurrently
        return out

    def release_worker(self, worker_id: str, reason: str) -> list[str]:
        """Immediately returns every lease of a worker known to be gone (no attempt is charged)."""
        now = self.clock()
        with db.tx(self.conn):
            ids = [r["id"] for r in self.conn.execute(
                "SELECT id FROM subtasks WHERE status='leased' AND lease_owner=?", (worker_id,))]
            for sid in ids:
                self.conn.execute(
                    "UPDATE subtasks SET status='queued', lease_owner=NULL, lease_expires_at=NULL,"
                    " attempts=MAX(attempts-1, 0), updated_at=? WHERE id=?", (now, sid))
                self._recovery("requeued", sid, reason, now)
        return ids

    def requeue_dead(self, subtask_id: str, extra_attempts: int = 1) -> None:
        """Manual or supervisor-driven second chance for a dead-lettered subtask."""
        now = self.clock()
        with db.tx(self.conn):
            n = self.conn.execute(
                "UPDATE subtasks SET status='queued', max_attempts=MIN(10, attempts + ?), not_before=0, finished_at=NULL,"
                " updated_at=? WHERE id=? AND status='dead'", (extra_attempts, now, subtask_id)).rowcount
            if n == 0:
                raise ValueError("subtask is not dead-lettered")
            self.conn.execute("UPDATE dead_letters SET requeued_at=? WHERE subtask_id=?", (now, subtask_id))
            self._recovery("requeued", subtask_id, "requeued from the dead-letter queue", now)

    def cancel_task(self, task_id: str) -> int:
        now = self.clock()
        with db.tx(self.conn):
            return self.conn.execute(
                "UPDATE subtasks SET status='cancelled', lease_owner=NULL, lease_expires_at=NULL, finished_at=?,"
                " updated_at=? WHERE task_id=? AND status IN ('blocked','queued','leased')", (now, now, task_id)).rowcount

    # ------------------------------------------------------------------ checkpoints

    def checkpoint(self, subtask_id: str, worker_id: str, state: dict) -> int:
        """Saves progress inside a subtask. A retried or resumed attempt reads it with last_checkpoint()."""
        now = self.clock()
        with db.tx(self.conn):
            r = self.conn.execute("SELECT lease_owner FROM subtasks WHERE id=? AND status='leased'",
                                  (subtask_id,)).fetchone()
            if not r or r["lease_owner"] != worker_id:
                raise LeaseLost(subtask_id)
            seq = self.conn.execute("SELECT COALESCE(MAX(seq),0)+1 s FROM checkpoints WHERE subtask_id=?",
                                    (subtask_id,)).fetchone()["s"]
            self.conn.execute("INSERT INTO checkpoints(subtask_id, seq, state_json, created_at) VALUES (?,?,?,?)",
                              (subtask_id, seq, json.dumps(REDACTOR.obj(state), default=str), now))
            self.conn.execute("UPDATE subtasks SET heartbeat_at=? WHERE id=?", (now, subtask_id))
        return seq

    def last_checkpoint(self, subtask_id: str) -> dict | None:
        r = self.conn.execute("SELECT state_json FROM checkpoints WHERE subtask_id=? ORDER BY seq DESC LIMIT 1",
                              (subtask_id,)).fetchone()
        return json.loads(r["state_json"]) if r else None

    # ------------------------------------------------------------------ reads

    def get(self, subtask_id: str) -> Subtask | None:
        r = self.conn.execute("SELECT * FROM subtasks WHERE id=?", (subtask_id,)).fetchone()
        return Subtask.of(r) if r else None

    def of_task(self, task_id: str) -> list[Subtask]:
        return [Subtask.of(r) for r in self.conn.execute("SELECT * FROM subtasks WHERE task_id=? ORDER BY seq",
                                                         (task_id,))]

    def dead_letters(self) -> list[dict]:
        return [dict(r) for r in self.conn.execute(
            "SELECT d.*, s.title, s.agent, s.task_id FROM dead_letters d JOIN subtasks s ON s.id = d.subtask_id"
            " WHERE d.requeued_at IS NULL ORDER BY d.created_at")]

    def counts(self) -> dict[str, int]:
        return {r["status"]: r["c"] for r in self.conn.execute("SELECT status, COUNT(*) c FROM subtasks GROUP BY status")}
