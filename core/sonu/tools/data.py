"""Database (the project's own SQLite file), memory and read-only security checks."""
from __future__ import annotations

import re
import sqlite3

from ..security import REDACTOR, PermissionDenied, ValidationError, injection_flags, safe_path
from .base import Tool, ToolContext, ToolResult, require

PROJECT_DB = "data/project.db"
_READ_SQL = re.compile(r"^\s*(select|with|pragma\s+table_info|explain)\b", re.I)
_DANGEROUS = re.compile(r"\b(attach|detach|load_extension|vacuum\s+into)\b|pragma\s+(?!table_info)", re.I)


class DatabaseTool(Tool):
    """Each project has its own SQLite database file in its workspace. SONU's own database is never reachable."""
    name = "database"
    description = "Query or change the project's own SQLite database (data/project.db)."
    actions = {"query": "low", "execute": "medium", "tables": "low"}

    def _path(self, ctx: ToolContext):
        return safe_path(ctx.workspace, PROJECT_DB)

    def _check(self, sql) -> str:
        if not isinstance(sql, str) or not sql.strip() or len(sql) > 20000:
            raise ValidationError("sql must be 1-20000 characters")
        if _DANGEROUS.search(sql):
            raise PermissionDenied("ATTACH, DETACH, extensions, VACUUM INTO and PRAGMAs are not allowed")
        if not sqlite3.complete_statement(sql) and not sqlite3.complete_statement(sql + ";"):
            raise ValidationError("incomplete SQL")
        return sql

    def do_tables(self, args, ctx) -> ToolResult:
        p = self._path(ctx)
        if not p.exists():
            return ToolResult(True, [])
        with sqlite3.connect(f"file:{p}?mode=ro", uri=True) as c:
            return ToolResult(True, [r[0] for r in c.execute("SELECT name FROM sqlite_master WHERE type='table'")])

    def do_query(self, args, ctx) -> ToolResult:
        sql = self._check(require(args, "sql")[0])
        if not _READ_SQL.match(sql):
            raise PermissionDenied("query only runs SELECT/WITH statements (use execute to change data)")
        p = self._path(ctx)
        if not p.exists():
            return ToolResult(False, error="the project database doesn't exist yet", status="error")
        c = sqlite3.connect(f"file:{p}?mode=ro", uri=True)  # read-only at the SQLite level, not just by convention
        try:
            cur = c.execute(sql, args.get("params", []))
            cols = [d[0] for d in cur.description or []]
            rows = [list(r) for r in cur.fetchmany(int(args.get("limit", 200)))]
        finally:
            c.close()
        return ToolResult(True, {"columns": cols, "rows": rows}, untrusted=True, evidence={"rows": len(rows)})

    def do_execute(self, args, ctx) -> ToolResult:
        sql = self._check(require(args, "sql")[0])
        p = self._path(ctx)
        p.parent.mkdir(parents=True, exist_ok=True)
        c = sqlite3.connect(p, isolation_level=None)
        try:
            c.execute("BEGIN IMMEDIATE")  # one transaction: all or nothing
            try:
                if args.get("script"):
                    from ..db import split_sql
                    for stmt in split_sql(sql):
                        if _DANGEROUS.search(stmt):
                            raise PermissionDenied("statement not allowed")
                        c.execute(stmt)
                    changed = c.total_changes
                else:
                    changed = c.execute(sql, args.get("params", [])).rowcount
                c.execute("COMMIT")
            except BaseException:
                c.execute("ROLLBACK")
                raise
        finally:
            c.close()
        return ToolResult(True, {"changed": changed}, evidence={"changed": changed})


class MemoryTool(Tool):
    """Agents read and write the CURRENT project's memory only (project_id comes from the context, never args)."""
    name = "memory"
    description = "Remember, recall and search the current project's memory."
    actions = {"remember": "low", "recall": "low", "search": "low", "history": "low"}

    def do_remember(self, args, ctx) -> ToolResult:
        key, content = require(args, "key", "content")
        kind = args.get("kind", "short")
        if kind == "long" and ctx.agent not in ("memory", "supervisor", "orchestrator"):
            raise PermissionDenied("only the memory and supervisor agents write long-term memory")
        m = ctx.services.memory.remember(ctx.project_id, key, content, kind=kind, source=ctx.agent,
                                         trusted=bool(args.get("trusted", False)) and ctx.agent in ("memory", "supervisor"),
                                         tags=args.get("tags", ""), task_id=args.get("task_id"))
        return ToolResult(True, {"key": m.key, "version": m.version}, evidence={"key": m.key, "version": m.version})

    def do_recall(self, args, ctx) -> ToolResult:
        (key,) = require(args, "key")
        m = ctx.services.memory.recall(ctx.project_id, key)
        if not m:
            return ToolResult(False, error="nothing remembered under that key", status="error")
        return ToolResult(True, {"key": m.key, "content": m.content, "version": m.version, "trusted": m.trusted},
                          untrusted=not m.trusted)

    def do_search(self, args, ctx) -> ToolResult:
        (query,) = require(args, "query")
        hits = ctx.services.memory.search(ctx.project_id, query, limit=int(args.get("limit", 8)))
        return ToolResult(True, [{"key": m.key, "content": m.content[:500], "kind": m.kind, "trusted": m.trusted}
                                 for m in hits], untrusted=any(not m.trusted for m in hits))

    def do_history(self, args, ctx) -> ToolResult:
        (key,) = require(args, "key")
        return ToolResult(True, [{"version": m.version, "content": m.content[:300], "source": m.source}
                                 for m in ctx.services.memory.history(ctx.project_id, key)])


SECRET_SCAN = [re.compile(p) for p in [r"AIza[0-9A-Za-z_\-]{30,}", r"gh[pousr]_[0-9A-Za-z]{30,}",
                                        r"-----BEGIN [A-Z ]*PRIVATE KEY-----", r"sk-[0-9A-Za-z_\-]{20,}",
                                        r"(?i)(password|passwd|api[_-]?key|secret)\s*[:=]\s*['\"][^'\"]{6,}['\"]"]]


class GuardTool(Tool):
    """Read-only security checks used by the security agent. It can inspect; it can't change permissions."""
    name = "guard"
    description = "Security checks: audit-chain verification, secret scan of the workspace, prompt-injection scan."
    actions = {"verify_audit": "low", "scan_secrets": "low", "scan_injection": "low", "permissions": "low"}

    def do_verify_audit(self, args, ctx) -> ToolResult:
        ok, n, msg = ctx.services.audit.verify()
        return ToolResult(ok, {"intact": ok, "events": n, "detail": msg}, error=None if ok else msg,
                          status="ok" if ok else "error", evidence={"intact": ok})

    def do_scan_secrets(self, args, ctx) -> ToolResult:
        root = ctx.workspace.resolve()
        findings = []
        for f in sorted(root.rglob("*")):
            if not f.is_file() or ".git" in f.parts or ".sonu-trash" in f.parts or f.stat().st_size > 1_000_000:
                continue
            try:
                text = f.read_text(encoding="utf-8", errors="ignore")
            except OSError:
                continue
            for p in SECRET_SCAN:
                for m in p.finditer(text):
                    line = text.count("\n", 0, m.start()) + 1
                    findings.append({"file": str(f.relative_to(root)), "line": line, "match": REDACTOR(m.group(0))[:12] + "…"})
        return ToolResult(True, {"findings": findings, "clean": not findings}, evidence={"findings": len(findings)})

    def do_scan_injection(self, args, ctx) -> ToolResult:
        (text,) = require(args, "text")
        flags = injection_flags(str(text))
        return ToolResult(True, {"flags": flags, "suspicious": bool(flags)})

    def do_permissions(self, args, ctx) -> ToolResult:
        agent = args.get("agent", ctx.agent)
        return ToolResult(True, ctx.services.permissions.of(agent))
