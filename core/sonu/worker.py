"""Background worker: leases subtasks, runs agents with heartbeats, checkpoints and time limits, and recovers work
left behind by crashed workers. Several workers (processes) may share one database."""
from __future__ import annotations

import os
import signal
import socket
import threading
import time
import uuid

from . import db
from .agents import StepFailed
from .queue import LeaseLost
from .security import SecurityError, ValidationError

SWEEP_EVERY_S = 5.0


class Cancelled(Exception):
    pass


class Hooks:
    """What an agent may do with its own subtask while running: checkpoint, resume, check for cancellation."""

    def __init__(self, worker, sub):
        self.worker, self.sub = worker, sub
        self.cancelled = threading.Event()
        self.resumed = False

    def checkpoint(self, state: dict) -> None:
        if self.cancelled.is_set():
            raise Cancelled()
        self.worker.rt.queue.checkpoint(self.sub.id, self.worker.id, state)

    def resume(self) -> dict | None:
        state = self.worker.rt.queue.last_checkpoint(self.sub.id)
        if state is not None and not self.resumed:
            self.resumed = True
            with db.tx(self.worker.rt.conn):
                self.worker.rt.conn.execute(
                    "INSERT INTO recovery_events(ts, kind, subtask_id, session_id, detail) VALUES (?,?,?,?,?)",
                    (time.time(), "resumed_from_checkpoint", self.sub.id, self.worker.id,
                     f"attempt {self.sub.attempts} resumes from the saved checkpoint"))
        return state

    def check_cancelled(self) -> None:
        if self.cancelled.is_set():
            raise Cancelled()


class Worker:
    def __init__(self, rt, worker_id: str | None = None, lease_s: float = 30, poll_s: float = 0.5,
                 agents: list[str] | None = None):
        self.rt = rt
        self.id = worker_id or f"w-{socket.gethostname()[:16]}-{os.getpid()}-{uuid.uuid4().hex[:4]}"
        self.lease_s = lease_s
        self.poll_s = poll_s
        self.agents = agents
        self.stop = threading.Event()
        self._last_sweep = 0.0

    # ------------------------------------------------------------------ session

    def start_session(self) -> None:
        from .runtime import detect_runtime
        now = time.time()
        with db.tx(self.rt.conn):
            self.rt.conn.execute(
                "INSERT INTO execution_sessions(id, pid, host, runtime, started_at, heartbeat_at, status)"
                " VALUES (?,?,?,?,?,?, 'running')"
                " ON CONFLICT(id) DO UPDATE SET status='running', heartbeat_at=excluded.heartbeat_at, ended_at=NULL",
                (self.id, os.getpid(), socket.gethostname(), detect_runtime()["kind"], now, now))
        self.rt.audit.record(self.id, "worker.start", self.id, "info", None, {"pid": os.getpid()})
        self.rt.logger.info("worker.start", worker=self.id)

    def end_session(self) -> None:
        with db.tx(self.rt.conn):
            self.rt.conn.execute("UPDATE execution_sessions SET status='stopped', ended_at=? WHERE id=?",
                                 (time.time(), self.id))
        self.rt.logger.info("worker.stop", worker=self.id)

    def _beat(self) -> None:
        with db.tx(self.rt.conn):
            self.rt.conn.execute("UPDATE execution_sessions SET heartbeat_at=? WHERE id=?", (time.time(), self.id))

    # ------------------------------------------------------------------ recovery sweep

    def sweep(self) -> dict:
        """Crash recovery: lost sessions, expired leases, stalled tasks, due automations."""
        rt, now = self.rt, time.time()
        lost = [r["id"] for r in rt.conn.execute(
            "SELECT id FROM execution_sessions WHERE status='running' AND heartbeat_at < ? AND id <> ?",
            (now - 3 * self.lease_s, self.id))]
        for sid in lost:
            with db.tx(rt.conn):
                rt.conn.execute("UPDATE execution_sessions SET status='lost', ended_at=? WHERE id=?", (now, sid))
                rt.conn.execute("INSERT INTO recovery_events(ts, kind, session_id, detail) VALUES (?, 'session_lost',"
                                " ?, 'worker stopped heart-beating; its leases are released')", (now, sid))
            rt.queue.release_worker(sid, f"worker {sid} was lost")
        expired = rt.queue.recover_expired()
        for task_id in rt.orchestrator.active_tasks():
            rt.orchestrator.advance(task_id)
        started = self.run_automations()
        if lost or expired:
            rt.metrics.inc("recoveries_total", by=len(lost) + len(expired))
            rt.logger.warn("recovery", lost_sessions=lost, expired_leases=expired)
        return {"lost_sessions": lost, "expired": expired, "automations": started}

    def run_automations(self) -> list[str]:
        out = []
        now = time.time()
        for a in self.rt.conn.execute("SELECT * FROM automations WHERE enabled=1 AND next_run_at <= ?", (now,)).fetchall():
            run_no = a["runs"] + 1
            with db.tx(self.rt.conn):
                n = self.rt.conn.execute(
                    "UPDATE automations SET runs=?, next_run_at=?, enabled=CASE WHEN ? >= max_runs THEN 0 ELSE 1 END"
                    " WHERE id=? AND runs=?", (run_no, now + a["every_s"], run_no, a["id"], a["runs"])).rowcount
            if n == 0:
                continue  # another worker took this run
            tid = self.rt.orchestrator.submit(a["project_id"], a["objective"], idempotency_key=f"auto:{a['id']}:{run_no}",
                                              source=f"automation:{a['id']}")
            with db.tx(self.rt.conn):
                self.rt.conn.execute("UPDATE automations SET last_task_id=? WHERE id=?", (tid, a["id"]))
            out.append(tid)
        return out

    # ------------------------------------------------------------------ main loop

    def run(self, until=None, max_idle_s: float | None = None, max_subtasks: int | None = None) -> int:
        """Processes work until stop is set, `until()` is true, idle for max_idle_s, or max_subtasks were run."""
        self.start_session()
        done, idle_since = 0, time.time()
        try:
            while not self.stop.is_set():
                now = time.time()
                if now - self._last_sweep >= SWEEP_EVERY_S:
                    self._last_sweep = now
                    self._beat()
                    self.sweep()
                if until and until():
                    break
                sub = self.rt.queue.lease(self.id, self.lease_s, self.agents)
                if sub is None:
                    if max_idle_s is not None and time.time() - idle_since > max_idle_s:
                        break
                    self._last_sweep = min(self._last_sweep, time.time() - SWEEP_EVERY_S + 1)  # sweep soon when idle
                    self.stop.wait(self.poll_s)
                    continue
                self.execute(sub)
                done += 1
                idle_since = time.time()
                if max_subtasks and done >= max_subtasks:
                    break
        finally:
            self.end_session()
        return done

    def execute(self, sub) -> str:
        rt = self.rt
        hooks = Hooks(self, sub)
        box: dict = {}
        with rt.tracer.span("subtask", trace_id=sub.task_id, agent=sub.agent, kind=sub.kind, subtask=sub.id) as span:
            ctx = rt.context_for(sub.project_id, sub.agent, sub.id, span["trace_id"])

            def target():
                try:
                    agent = rt.agents.get(sub.agent)
                    box["result"] = agent.perform(sub, rt, ctx, hooks)
                except BaseException as e:  # reported below; never kills the worker
                    box["error"] = e

            t = threading.Thread(target=target, daemon=True, name=f"agent-{sub.agent}")
            t.start()
            deadline = time.time() + sub.timeout_s
            beat_every = max(1.0, self.lease_s / 3)
            while t.is_alive():
                t.join(min(beat_every, max(0.05, deadline - time.time())))
                if not t.is_alive():
                    break
                if time.time() >= deadline:
                    hooks.cancelled.set()
                    box["error"] = StepFailed(f"timed out after {sub.timeout_s:.0f}s", retryable=True)
                    break
                try:
                    rt.queue.heartbeat(sub.id, self.id, self.lease_s)
                except LeaseLost:
                    hooks.cancelled.set()  # someone else owns it now: stop and report nothing
                    rt.logger.warn("lease.lost", subtask=sub.id)
                    return "lease_lost"
            status = self._report(sub, box)
            span["attrs"]["status"] = status
        if sub.kind != "learn":
            rt.orchestrator.advance(sub.task_id)
        return status

    def _report(self, sub, box) -> str:
        rt = self.rt
        err = box.get("error")
        try:
            if err is None:
                result = box.get("result") or {}
                rt.queue.complete(sub.id, self.id, result)
                rt.bus.send(project_id=sub.project_id, task_id=sub.task_id, sender=sub.agent, recipient="orchestrator",
                            kind="result", topic="subtask.result", trusted=not result.get("untrusted"),
                            body={"subtask_id": sub.id, "ok": True, "summary": str(result.get("summary", ""))[:500]})
                rt.metrics.inc("subtasks_total", agent=sub.agent, status="succeeded")
                return "succeeded"
            if isinstance(err, Cancelled):
                err = StepFailed("cancelled (time limit or lease lost)", retryable=True)
            retryable = getattr(err, "retryable", not isinstance(err, (SecurityError, ValidationError, KeyError)))
            msg = str(err) if isinstance(err, (StepFailed, SecurityError)) else f"{type(err).__name__}: {err}"
            if "timed out" in msg:
                with db.tx(rt.conn):
                    rt.conn.execute("INSERT INTO recovery_events(ts, kind, subtask_id, session_id, detail)"
                                    " VALUES (?, 'timeout', ?, ?, ?)", (time.time(), sub.id, self.id, msg[:500]))
            status = rt.queue.fail(sub.id, self.id, msg, retryable=retryable)
            rt.bus.send(project_id=sub.project_id, task_id=sub.task_id, sender=sub.agent, recipient="supervisor",
                        kind="error", topic="subtask.failed",
                        body={"subtask_id": sub.id, "error": msg[:500], "will_retry": status == "queued"})
            rt.metrics.inc("subtasks_total", agent=sub.agent, status="retry" if status == "queued" else "dead")
            rt.logger.warn("subtask.failed", subtask=sub.id, agent=sub.agent, error=msg[:300], next=status)
            return status
        except LeaseLost:
            return "lease_lost"


def install_signal_handlers(worker: Worker) -> None:
    def handler(signum, frame):
        worker.stop.set()
    signal.signal(signal.SIGTERM, handler)
    signal.signal(signal.SIGINT, handler)
