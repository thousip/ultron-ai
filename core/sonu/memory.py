"""Project-scoped, versioned memory with full-text retrieval.

Kinds:
- working: scratch state of one running task; expires when the task ends.
- short:   recent facts (default 7 days).
- long:    durable project knowledge (no expiry): decisions, successful solutions, preferences.

Every function takes a project_id and every SQL statement filters by it, so memory never crosses projects.
Writing a key that already exists creates a new version; old versions stay readable (history, rollback).
"""
from __future__ import annotations

import re
import sqlite3
import time
from dataclasses import dataclass

from . import db
from .security import REDACTOR, Untrusted, ValidationError, check_text

SHORT_TTL_S = 7 * 24 * 3600
KINDS = ("working", "short", "long")


@dataclass
class Memory:
    id: int
    project_id: str
    kind: str
    key: str
    content: str
    tags: str
    source: str
    trusted: bool
    version: int
    task_id: str | None
    created_at: float

    @staticmethod
    def of(r: sqlite3.Row) -> "Memory":
        return Memory(r["id"], r["project_id"], r["kind"], r["key"], r["content"], r["tags"], r["source"],
                      bool(r["trusted"]), r["version"], r["task_id"], r["created_at"])

    def as_context(self) -> str:
        if self.trusted:
            return f"[{self.kind}] {self.key}: {self.content}"
        return f"[{self.kind}] {self.key}: " + Untrusted(self.content, f"memory:{self.source}").wrap(2000)


_LIVE = "(expires_at IS NULL OR expires_at > ?)"


class MemoryStore:
    def __init__(self, conn: sqlite3.Connection):
        self.conn = conn

    def remember(self, project_id: str, key: str, content: str, *, kind: str = "short", source: str = "system",
                 trusted: bool = True, tags: str = "", task_id: str | None = None, ttl_s: float | None = None) -> Memory:
        if kind not in KINDS:
            raise ValidationError(f"memory kind must be one of {KINDS}")
        key = check_text(key, "memory key", 200)
        content = REDACTOR(check_text(content, "memory content", 20000))  # secrets never reach memory
        tags = check_text(tags, "tags", 500, allow_empty=True)
        now = time.time()
        if ttl_s is None:
            ttl_s = SHORT_TTL_S if kind == "short" else None
        expires = now + ttl_s if ttl_s else None
        with db.tx(self.conn):
            cur = self.conn.execute(
                "SELECT version, content, kind, trusted FROM memory_records WHERE project_id=? AND key=? AND current=1",
                (project_id, key)).fetchone()
            if cur and cur["content"] == content and cur["kind"] == kind and bool(cur["trusted"]) == trusted:
                # Same fact again: refresh the expiry instead of adding a version.
                self.conn.execute("UPDATE memory_records SET expires_at=? WHERE project_id=? AND key=? AND current=1",
                                  (expires, project_id, key))
            else:
                version = 1
                if cur:
                    version = cur["version"] + 1
                else:
                    last = self.conn.execute("SELECT MAX(version) v FROM memory_records WHERE project_id=? AND key=?",
                                             (project_id, key)).fetchone()
                    version = (last["v"] or 0) + 1
                self.conn.execute("UPDATE memory_records SET current=0 WHERE project_id=? AND key=? AND current=1",
                                  (project_id, key))
                self.conn.execute(
                    "INSERT INTO memory_records(project_id, kind, key, content, tags, source, trusted, version, current,"
                    " task_id, expires_at, created_at) VALUES (?,?,?,?,?,?,?,?,1,?,?,?)",
                    (project_id, kind, key, content, tags, source, int(trusted), version, task_id, expires, now))
        return self.recall(project_id, key)

    def recall(self, project_id: str, key: str) -> Memory | None:
        r = self.conn.execute(
            f"SELECT * FROM memory_records WHERE project_id=? AND key=? AND current=1 AND {_LIVE}",
            (project_id, key, time.time())).fetchone()
        return Memory.of(r) if r else None

    def history(self, project_id: str, key: str) -> list[Memory]:
        return [Memory.of(r) for r in self.conn.execute(
            "SELECT * FROM memory_records WHERE project_id=? AND key=? ORDER BY version", (project_id, key))]

    def rollback(self, project_id: str, key: str, version: int, source: str = "user") -> Memory:
        """Makes an old version current again, as a NEW version (history is never rewritten)."""
        old = self.conn.execute("SELECT * FROM memory_records WHERE project_id=? AND key=? AND version=?",
                                (project_id, key, version)).fetchone()
        if not old:
            raise ValidationError("no such memory version")
        return self.remember(project_id, key, old["content"], kind=old["kind"], source=source,
                             trusted=bool(old["trusted"]), tags=old["tags"])

    def forget(self, project_id: str, key: str) -> bool:
        """Soft delete: the record expires now. History stays (recoverable with rollback)."""
        with db.tx(self.conn):
            n = self.conn.execute("UPDATE memory_records SET expires_at=? WHERE project_id=? AND key=? AND current=1",
                                  (time.time() - 0.001, project_id, key)).rowcount
        return n > 0

    def search(self, project_id: str, query: str, limit: int = 8, kinds: tuple[str, ...] = KINDS,
               include_untrusted: bool = True) -> list[Memory]:
        words = [w for w in re.findall(r"[\w]+", query.lower()) if len(w) > 1][:12]
        if not words:
            return []
        match = " OR ".join(f'"{w}"' for w in words)
        kind_q = ",".join("?" * len(kinds))
        trust_q = "" if include_untrusted else " AND m.trusted = 1"
        rows = self.conn.execute(
            f"SELECT m.* FROM memory_fts f JOIN memory_records m ON m.id = f.rowid"
            f" WHERE memory_fts MATCH ? AND m.project_id = ? AND m.current = 1 AND m.kind IN ({kind_q})"
            f" AND (m.expires_at IS NULL OR m.expires_at > ?){trust_q}"
            f" ORDER BY bm25(memory_fts), m.created_at DESC LIMIT ?",
            (match, project_id, *kinds, time.time(), limit)).fetchall()
        return [Memory.of(r) for r in rows]

    def recent(self, project_id: str, kind: str, limit: int = 10) -> list[Memory]:
        return [Memory.of(r) for r in self.conn.execute(
            f"SELECT * FROM memory_records WHERE project_id=? AND kind=? AND current=1 AND {_LIVE}"
            " ORDER BY created_at DESC LIMIT ?", (project_id, kind, time.time(), limit))]

    def working(self, project_id: str, task_id: str) -> list[Memory]:
        return [Memory.of(r) for r in self.conn.execute(
            f"SELECT * FROM memory_records WHERE project_id=? AND task_id=? AND kind='working' AND current=1 AND {_LIVE}"
            " ORDER BY created_at", (project_id, task_id, time.time()))]

    def end_task(self, project_id: str, task_id: str) -> int:
        """Working memory of a finished task expires (kept for history, out of retrieval)."""
        with db.tx(self.conn):
            return self.conn.execute(
                "UPDATE memory_records SET expires_at=? WHERE project_id=? AND task_id=? AND kind='working'"
                " AND (expires_at IS NULL OR expires_at > ?)",
                (time.time() - 0.001, project_id, task_id, time.time())).rowcount

    def context(self, project_id: str, objective: str, budget_chars: int = 4000) -> str:
        """Context for planning: the best-matching memories first, then recent long-term ones, within a budget."""
        seen, parts, used = set(), [], 0
        for m in self.search(project_id, objective, limit=10) + self.recent(project_id, "long", 5):
            if m.id in seen:
                continue
            seen.add(m.id)
            line = m.as_context()
            if used + len(line) > budget_chars:
                break
            parts.append(line)
            used += len(line)
        return "\n".join(parts)

    def prune(self) -> int:
        """Physically removes expired short-term and working records older than 30 days (long-term is kept)."""
        cutoff = time.time() - 30 * 24 * 3600
        with db.tx(self.conn):
            return self.conn.execute(
                "DELETE FROM memory_records WHERE kind IN ('short','working') AND expires_at IS NOT NULL"
                " AND expires_at < ?", (cutoff,)).rowcount
