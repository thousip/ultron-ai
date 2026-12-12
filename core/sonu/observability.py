"""Structured logs (JSON lines), metrics and trace spans. Everything passes through the redactor first."""
from __future__ import annotations

import contextlib
import json
import sqlite3
import sys
import threading
import time
import uuid

from . import db
from .security import REDACTOR

_lock = threading.Lock()


class Logger:
    """Writes one JSON object per line: {"ts", "level", "event", ...fields}. Secrets are masked."""

    def __init__(self, path: str | None = None, stream=None, level: str = "info"):
        self.path = path
        self.stream = stream if stream is not None else (None if path else sys.stderr)
        self.min = _LEVELS[level]

    def log(self, level: str, event: str, **fields) -> None:
        if _LEVELS[level] < self.min:
            return
        rec = {"ts": round(time.time(), 3), "level": level, "event": event}
        rec.update(REDACTOR.obj(fields))
        line = json.dumps(rec, default=str, ensure_ascii=False)
        with _lock:
            if self.path:
                with open(self.path, "a", encoding="utf-8") as f:
                    f.write(line + "\n")
            if self.stream:
                self.stream.write(line + "\n")
                self.stream.flush()

    def debug(self, event, **f): self.log("debug", event, **f)
    def info(self, event, **f): self.log("info", event, **f)
    def warn(self, event, **f): self.log("warn", event, **f)
    def error(self, event, **f): self.log("error", event, **f)


_LEVELS = {"debug": 10, "info": 20, "warn": 30, "error": 40}
NULL_LOGGER = Logger(stream=open("/dev/null", "w"), level="error")


def _labels(labels: dict | None) -> str:
    return ",".join(f"{k}={labels[k]}" for k in sorted(labels or {}))


class Metrics:
    def __init__(self, conn: sqlite3.Connection):
        self.conn = conn

    def inc(self, name: str, by: float = 1, **labels) -> None:
        with db.tx(self.conn):
            self.conn.execute(
                "INSERT INTO metrics(name, labels, kind, value, updated_at) VALUES (?,?, 'counter', ?, ?)"
                " ON CONFLICT(name, labels) DO UPDATE SET value = value + excluded.value, updated_at = excluded.updated_at",
                (name, _labels(labels), by, time.time()),
            )

    def gauge(self, name: str, value: float, **labels) -> None:
        with db.tx(self.conn):
            self.conn.execute(
                "INSERT INTO metrics(name, labels, kind, value, updated_at) VALUES (?,?, 'gauge', ?, ?)"
                " ON CONFLICT(name, labels) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at",
                (name, _labels(labels), value, time.time()),
            )

    def get(self, name: str, **labels) -> float:
        r = self.conn.execute("SELECT value FROM metrics WHERE name=? AND labels=?", (name, _labels(labels))).fetchone()
        return r["value"] if r else 0.0

    def all(self) -> list[dict]:
        return [dict(r) for r in self.conn.execute("SELECT name, labels, kind, value FROM metrics ORDER BY name, labels")]

    def prometheus(self) -> str:
        """Prometheus text format, so any free scraper or `curl` can read it."""
        lines = []
        for m in self.all():
            lab = "{" + ",".join(f'{p.split("=", 1)[0]}="{p.split("=", 1)[1]}"' for p in m["labels"].split(",") if p) + "}" \
                if m["labels"] else ""
            lines.append(f"sonu_{m['name']}{lab} {m['value']}")
        return "\n".join(lines) + "\n"


class Tracer:
    def __init__(self, conn: sqlite3.Connection):
        self.conn = conn

    @contextlib.contextmanager
    def span(self, name: str, trace_id: str | None = None, parent_id: str | None = None, **attrs):
        span_id = uuid.uuid4().hex[:16]
        trace_id = trace_id or uuid.uuid4().hex
        start = time.time()
        status = "ok"
        holder = {"id": span_id, "trace_id": trace_id, "attrs": attrs}
        try:
            yield holder
        except BaseException as e:
            status = "error"
            holder["attrs"]["error"] = type(e).__name__
            raise
        finally:
            with db.tx(self.conn):
                self.conn.execute(
                    "INSERT INTO spans(id, trace_id, parent_id, name, attrs_json, status, started_at, duration_ms)"
                    " VALUES (?,?,?,?,?,?,?,?)",
                    (span_id, trace_id, parent_id, name, json.dumps(REDACTOR.obj(holder["attrs"]), default=str),
                     status, start, int((time.time() - start) * 1000)),
                )

    def trace(self, trace_id: str) -> list[dict]:
        return [dict(r) for r in self.conn.execute("SELECT * FROM spans WHERE trace_id=? ORDER BY started_at",
                                                   (trace_id,))]
