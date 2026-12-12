"""Agent-to-agent messages, stored in SQLite (durable inbox per agent; survives restarts).

Every message has a contract (required body fields per topic). A message that breaks its contract is refused when
sent, so agents never receive malformed work. Bodies are redacted; `trusted=False` marks bodies that carry outside
content (web pages, tool output), which receivers must treat as data.
"""
from __future__ import annotations

import json
import sqlite3
import time

from . import db
from .security import REDACTOR, ValidationError

# topic -> (allowed kinds, required body fields)
CONTRACTS: dict[str, tuple[set[str], set[str]]] = {
    "task.created":      ({"event"}, {"task_id", "objective"}),
    "task.planned":      ({"event"}, {"task_id", "steps"}),
    "task.finished":     ({"event"}, {"task_id", "status"}),
    "subtask.assign":    ({"request"}, {"subtask_id", "title"}),
    "subtask.result":    ({"result"}, {"subtask_id", "ok", "summary"}),
    "subtask.failed":    ({"error"}, {"subtask_id", "error", "will_retry"}),
    "subtask.reassigned": ({"event"}, {"subtask_id", "from_agent", "to_agent"}),
    "verify.result":     ({"result"}, {"task_id", "passed", "checks"}),
    "agent.created":     ({"event"}, {"agent", "created_by"}),
    "help.request":      ({"request"}, {"question"}),
    "help.answer":       ({"result"}, {"answer"}),
    "security.alert":    ({"event"}, {"reason"}),
}


class MessageBus:
    def __init__(self, conn: sqlite3.Connection):
        self.conn = conn

    def send(self, *, project_id: str, sender: str, recipient: str, kind: str, topic: str, body: dict,
             task_id: str | None = None, correlation_id: str | None = None, trusted: bool = True) -> int:
        contract = CONTRACTS.get(topic)
        if contract is None:
            raise ValidationError(f"unknown message topic '{topic}'")
        kinds, required = contract
        if kind not in kinds:
            raise ValidationError(f"topic '{topic}' doesn't allow kind '{kind}'")
        missing = required - set(body)
        if missing:
            raise ValidationError(f"message '{topic}' is missing {sorted(missing)}")
        payload = json.dumps(REDACTOR.obj(body), default=str)
        if len(payload) > 64_000:
            raise ValidationError("message body is too large")
        with db.tx(self.conn):
            cur = self.conn.execute(
                "INSERT INTO messages(project_id, task_id, sender, recipient, kind, topic, correlation_id, body_json,"
                " trusted, created_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                (project_id, task_id, sender, recipient, kind, topic, correlation_id, payload, int(trusted), time.time()))
            return cur.lastrowid

    def inbox(self, recipient: str, limit: int = 50, project_id: str | None = None) -> list[dict]:
        q = "SELECT * FROM messages WHERE recipient IN (?, '*') AND acked_at IS NULL"
        params: list = [recipient]
        if project_id:
            q += " AND project_id=?"
            params.append(project_id)
        q += " ORDER BY id LIMIT ?"
        params.append(limit)
        return [_row(r) for r in self.conn.execute(q, params)]

    def ack(self, ids: list[int], recipient: str) -> int:
        if not ids:
            return 0
        with db.tx(self.conn):
            return self.conn.execute(
                f"UPDATE messages SET acked_at=? WHERE id IN ({','.join('?' * len(ids))}) AND recipient=?"
                " AND acked_at IS NULL", (time.time(), *ids, recipient)).rowcount

    def thread(self, task_id: str) -> list[dict]:
        return [_row(r) for r in self.conn.execute("SELECT * FROM messages WHERE task_id=? ORDER BY id", (task_id,))]


def _row(r: sqlite3.Row) -> dict:
    d = dict(r)
    d["body"] = json.loads(d.pop("body_json"))
    d["trusted"] = bool(d["trusted"])
    return d
