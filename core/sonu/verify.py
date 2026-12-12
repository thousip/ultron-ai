"""Independent outcome verification. Checks RE-OBSERVE the world through the testing agent's own tools; a step's
"ok" is never taken as proof. Each check returns passed + detail + level ('full' = re-observed, 'reported' =
only the acting tool's own report exists, e.g. Android intents, which can't be re-observed from Termux)."""
from __future__ import annotations

import json

from .security import ValidationError

CHECK_TYPES = {
    "file_exists": {"path"},
    "file_contains": {"path", "text"},
    "file_sha256": {"path", "sha256"},
    "command_succeeds": {"argv"},
    "memory_has": {"key"},
    "git_committed": {"message"},
    "db_table_exists": {"table"},
    "db_rows_min": {"sql", "min"},
    "automation_exists": {"objective"},
    "result_min": {"step", "path", "min"},
    "result_equals": {"step", "path", "value"},
    "audit_intact": set(),
    "android_reported": {"step"},
}


def validate_checks(checks) -> list[dict]:
    if not isinstance(checks, list) or not checks:
        raise ValidationError("a plan needs at least one verification check")
    for c in checks:
        if not isinstance(c, dict) or c.get("type") not in CHECK_TYPES:
            raise ValidationError(f"unknown check {c!r:.80}")
        missing = CHECK_TYPES[c["type"]] - set(c)
        if missing:
            raise ValidationError(f"check {c['type']} is missing {sorted(missing)}")
    return checks


class Verifier:
    def __init__(self, rt):
        self.rt = rt

    def run(self, checks: list[dict], ctx, task_id: str) -> list[dict]:
        out = []
        for c in checks:
            try:
                passed, detail, level = getattr(self, "_" + c["type"])(c, ctx, task_id)
            except Exception as e:  # a broken check is a failed check, never a pass
                passed, detail, level = False, f"check error: {type(e).__name__}: {e}", "full"
            out.append({"check": c, "passed": bool(passed), "detail": str(detail)[:500], "level": level})
        return out

    def _call(self, ctx, tool, action, args):
        return self.rt.tools.invoke(tool, action, args, ctx)

    def _file_exists(self, c, ctx, task_id):
        r = self._call(ctx, "files", "exists", {"path": c["path"]})
        return r.ok and r.output is True, f"{c['path']} exists={r.output}" if r.ok else r.error, "full"

    def _file_contains(self, c, ctx, task_id):
        r = self._call(ctx, "files", "read", {"path": c["path"]})
        if not r.ok:
            return False, r.error, "full"
        return c["text"] in r.output, f"{c['path']} {'contains' if c['text'] in r.output else 'lacks'} expected text", "full"

    def _file_sha256(self, c, ctx, task_id):
        r = self._call(ctx, "files", "stat", {"path": c["path"]})
        if not r.ok:
            return False, r.error, "full"
        return r.output.get("sha256") == c["sha256"], f"sha256 {r.output.get('sha256', '')[:12]}", "full"

    def _command_succeeds(self, c, ctx, task_id):
        r = self._call(ctx, "shell", "run", {"argv": c["argv"], "timeout_s": c.get("timeout_s", 120)})
        code = (r.output or {}).get("exit_code") if isinstance(r.output, dict) else None
        return r.ok and code == 0, f"exit code {code}; {r.error or ''}".strip(), "full"

    def _memory_has(self, c, ctx, task_id):
        r = self._call(ctx, "memory", "recall", {"key": c["key"]})
        if not r.ok:
            return False, r.error, "full"
        want = c.get("text")
        ok = want is None or want in r.output["content"]
        return ok, f"memory '{c['key']}' v{r.output['version']}", "full"

    def _git_committed(self, c, ctx, task_id):
        r = self._call(ctx, "git", "log", {"n": 20})
        return r.ok and c["message"] in (r.output or ""), "commit found" if r.ok and c["message"] in r.output else \
            (r.error or "commit not in recent history"), "full"

    def _db_table_exists(self, c, ctx, task_id):
        r = self._call(ctx, "database", "tables", {})
        return r.ok and c["table"] in (r.output or []), f"tables: {r.output}", "full"

    def _db_rows_min(self, c, ctx, task_id):
        r = self._call(ctx, "database", "query", {"sql": c["sql"], "params": c.get("params", [])})
        if not r.ok:
            return False, r.error, "full"
        rows = r.output["rows"]
        n = rows[0][0] if rows and len(rows[0]) == 1 and isinstance(rows[0][0], int) else len(rows)
        return n >= c["min"], f"{n} row(s), need ≥ {c['min']}", "full"

    def _automation_exists(self, c, ctx, task_id):
        r = self._call(ctx, "automation", "list", {})
        found = r.ok and any(a["objective"] == c["objective"] and a["enabled"] for a in r.output)
        return found, "scheduled" if found else "not found", "full"

    def _audit_intact(self, c, ctx, task_id):
        r = self._call(ctx, "guard", "verify_audit", {})
        return r.ok, (r.output or {}).get("detail", r.error), "full"

    def _step_result(self, task_id, step):
        row = self.rt.conn.execute("SELECT result_json FROM subtasks WHERE task_id=? AND status='succeeded' AND"
                                   " json_extract(input_json, '$.step_id')=? ORDER BY seq DESC LIMIT 1",
                                   (task_id, step)).fetchone()
        if not row:
            raise ValidationError(f"step {step} has no successful result")
        return json.loads(row["result_json"])

    @staticmethod
    def _dig(obj, path):
        for part in path.split("."):
            if part:
                obj = obj[int(part)] if isinstance(obj, list) else obj.get(part) if isinstance(obj, dict) else None
        return obj

    def _result_min(self, c, ctx, task_id):
        v = self._dig(self._step_result(task_id, c["step"]), c["path"])
        n = len(v) if isinstance(v, (list, str, dict)) else (v or 0)
        return n >= c["min"], f"{c['path']} size {n}, need ≥ {c['min']}", "full"

    def _result_equals(self, c, ctx, task_id):
        v = self._dig(self._step_result(task_id, c["step"]), c["path"])
        return v == c["value"], f"{c['path']} = {str(v)[:80]}", "full"

    def _android_reported(self, c, ctx, task_id):
        res = self._step_result(task_id, c["step"])
        outs = [a.get("evidence", {}).get("am_output", "") for a in res.get("actions", [])]
        ok = bool(outs) and all("Starting" in o and "Error" not in o for o in outs)
        return ok, "Android reported the intent started (screen not re-observed)", "reported"
