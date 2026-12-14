"""Tool interface, registry and the single checked path through which agents call tools."""
from __future__ import annotations

import json
import sqlite3
import threading
import time
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

from .. import db
from ..security import REDACTOR, Audit, PermissionDenied, Permissions, SecurityError, Untrusted, ValidationError


@dataclass
class ToolResult:
    ok: bool
    output: Any = None
    error: str | None = None
    status: str = "ok"             # ok | error | timeout | unavailable | denied
    untrusted: bool = False         # True = output holds outside content (treat as data)
    evidence: dict = field(default_factory=dict)  # facts a verifier can re-check (paths, hashes, exit codes ...)

    def text(self, limit: int = 4000) -> str:
        out = self.output if isinstance(self.output, str) else json.dumps(self.output, default=str)
        return (out or "")[:limit]

    def as_data(self, source: str) -> Untrusted | str:
        return Untrusted(self.text(), source) if self.untrusted else self.text()


@dataclass
class ToolContext:
    project_id: str
    workspace: Path
    agent: str
    subtask_id: str | None = None
    trace_id: str | None = None
    config: dict = field(default_factory=dict)
    services: Any = None          # the Runtime (memory, queue, secrets ...) for tools that need it


class Tool:
    name: str = ""
    description: str = ""
    actions: dict[str, str] = {}   # action -> risk: low | medium | high

    def available(self) -> tuple[bool, str | None]:
        return True, None

    def run(self, action: str, args: dict, ctx: ToolContext) -> ToolResult:
        fn = getattr(self, f"do_{action}", None)
        if fn is None or action not in self.actions:
            return ToolResult(False, error=f"{self.name} has no action '{action}'", status="error")
        return fn(args, ctx)


def require(args: dict, *names: str) -> list:
    out = []
    for n in names:
        if n not in args:
            raise ValidationError(f"missing argument '{n}'")
        out.append(args[n])
    return out


class ToolRegistry:
    """Registered tools. invoke() is the only way agents reach a tool:
    permission check -> argument validation -> run with a time limit -> redacted record + audit + metrics."""

    def __init__(self, conn: sqlite3.Connection, permissions: Permissions, audit: Audit, metrics=None, logger=None):
        self.conn = conn
        self.permissions = permissions
        self.audit = audit
        self.metrics = metrics
        self.logger = logger
        self.tools: dict[str, Tool] = {}

    def register(self, tool: Tool) -> None:
        if not tool.name or not tool.actions:
            raise ValidationError("a tool needs a name and at least one action")
        for risk in tool.actions.values():
            if risk not in ("low", "medium", "high"):
                raise ValidationError(f"unknown risk level {risk}")
        self.tools[tool.name] = tool
        ok, reason = tool.available()
        with db.tx(self.conn):
            self.conn.execute(
                "INSERT INTO tools(name, description, actions_json, available, unavailable_reason, registered_at)"
                " VALUES (?,?,?,?,?,?) ON CONFLICT(name) DO UPDATE SET description=excluded.description,"
                " actions_json=excluded.actions_json, available=excluded.available,"
                " unavailable_reason=excluded.unavailable_reason, registered_at=excluded.registered_at",
                (tool.name, tool.description, json.dumps(tool.actions), int(ok), reason, time.time()))

    def catalogue(self) -> list[dict]:
        return [dict(r) for r in self.conn.execute("SELECT * FROM tools ORDER BY name")]

    def risk(self, tool: str, action: str) -> str:
        return self.tools[tool].actions[action]

    def invoke(self, tool_name: str, action: str, args: dict, ctx: ToolContext, timeout_s: float = 60) -> ToolResult:
        start = time.time()
        tool = self.tools.get(tool_name)
        if tool is None or action not in tool.actions:
            res = ToolResult(False, error=f"unknown tool action {tool_name}.{action}", status="error")
            self._record(ctx, tool_name, action, args, res, start)
            return res
        try:
            self.permissions.require(ctx.agent, tool_name, action, ctx.project_id)
        except PermissionDenied as e:
            res = ToolResult(False, error=str(e), status="denied")
            self._record(ctx, tool_name, action, args, res, start)
            return res
        ok, reason = tool.available()
        if not ok:
            res = ToolResult(False, error=f"{tool_name} is not available here: {reason}", status="unavailable")
            self._record(ctx, tool_name, action, args, res, start)
            return res
        if not isinstance(args, dict):
            res = ToolResult(False, error="arguments must be an object", status="error")
            self._record(ctx, tool_name, action, {}, res, start)
            return res
        res = _run_with_timeout(tool, action, args, ctx, timeout_s)
        risk = tool.actions[action]
        if risk in ("medium", "high") or res.status == "denied":
            self.audit.record(ctx.agent, "tool.call", f"{tool_name}.{action}",
                              "deny" if res.status == "denied" else "allow", ctx.project_id,
                              {"risk": risk, "status": res.status, "args": _short_args(args)})
        self._record(ctx, tool_name, action, args, res, start)
        return res

    def _record(self, ctx: ToolContext, tool: str, action: str, args: dict, res: ToolResult, start: float) -> None:
        dur = int((time.time() - start) * 1000)
        with db.tx(self.conn):
            self.conn.execute(
                "INSERT INTO tool_executions(project_id, subtask_id, agent, tool, action, args_json, status,"
                " output_excerpt, error, trace_id, started_at, duration_ms) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                (ctx.project_id, ctx.subtask_id, ctx.agent, tool, action,
                 json.dumps(REDACTOR.obj(_short_args(args)), default=str), res.status,
                 REDACTOR(res.text(500)) if res.ok else None, REDACTOR(res.error)[:1000] if res.error else None,
                 ctx.trace_id, start, dur))
        if self.metrics:
            self.metrics.inc("tool_calls_total", tool=tool, status=res.status)
        if self.logger:
            self.logger.info("tool.call", tool=tool, action=action, agent=ctx.agent, status=res.status, ms=dur,
                             project=ctx.project_id, trace=ctx.trace_id)


def _short_args(args) -> dict:
    if not isinstance(args, dict):
        return {}
    return {k: (v[:200] + "…" if isinstance(v, str) and len(v) > 200 else v) for k, v in args.items()}


def _run_with_timeout(tool: Tool, action: str, args: dict, ctx: ToolContext, timeout_s: float) -> ToolResult:
    """Runs a tool action in a thread with a deadline. Tools with child processes also enforce their own limits."""
    box: dict = {}

    def target():
        try:
            box["r"] = tool.run(action, args, ctx)
        except (SecurityError, ValidationError) as e:
            box["r"] = ToolResult(False, error=str(e), status="denied" if isinstance(e, PermissionDenied) else "error")
        except Exception as e:  # a tool bug must not crash the worker
            box["r"] = ToolResult(False, error=f"{type(e).__name__}: {e}", status="error")

    t = threading.Thread(target=target, daemon=True, name=f"tool-{tool.name}")
    t.start()
    t.join(timeout_s)
    if t.is_alive():
        return ToolResult(False, error=f"{tool.name}.{action} timed out after {timeout_s:.0f}s", status="timeout")
    r = box.get("r") or ToolResult(False, error="tool returned nothing", status="error")
    if not isinstance(r, ToolResult):
        return ToolResult(False, error="tool returned an invalid result", status="error")
    return r
