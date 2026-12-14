"""Android actions (through Termux's `am` / termux-* commands) and recurring automations.

Android control is OFF unless SONU_ANDROID=1 is set: tests and cloud runs must never open apps on the phone.
On a cloud machine `am` doesn't exist and every action reports "unavailable" (never a fake success).
The ULTRON app's own phone control (Accessibility, calls, notifications) stays in the app, behind its confirmations
(D17, D22); SONU Core only gets the safe intents below.
"""
from __future__ import annotations

import os
import re
import shutil
import subprocess
import time
import uuid

from .. import db
from ..security import PermissionDenied, ValidationError, check_text
from .base import Tool, ToolContext, ToolResult, require

_PKG = re.compile(r"^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+$")
BLOCKED_PACKAGES = re.compile(r"(bank|pay|upi|wallet|phonepe|paytm|gpay|sbi|hdfc|icici|axis|kotak)", re.I)


class AndroidTool(Tool):
    name = "android"
    description = "Open URLs/apps and post notifications on the Android phone (Termux). Off unless SONU_ANDROID=1."
    actions = {"status": "low", "open_url": "high", "launch_app": "high", "notify": "medium"}

    def available(self):
        if os.environ.get("SONU_ANDROID") != "1":
            return False, "Android control is off (set SONU_ANDROID=1 on the phone to allow it)"
        if not shutil.which("am"):
            return False, "Termux 'am' command not found (not running on the phone)"
        return True, None

    def _am(self, *args) -> subprocess.CompletedProcess:
        return subprocess.run(["am", *args], capture_output=True, text=True, timeout=20)

    @staticmethod
    def _started(r: subprocess.CompletedProcess) -> tuple[bool, str]:
        out = (r.stdout + r.stderr).strip()
        # `am start` prints "Starting: Intent {...}" and exits 0 even for some failures; errors say "Error".
        ok = r.returncode == 0 and "Error" not in out and "Exception" not in out
        return ok, out[-500:]

    def do_status(self, args, ctx) -> ToolResult:
        return ToolResult(True, {"am": shutil.which("am"), "termux_notification": shutil.which("termux-notification")})

    def do_open_url(self, args, ctx) -> ToolResult:
        (url,) = require(args, "url")
        if not isinstance(url, str) or not re.match(r"^https://[^\s]{3,1900}$", url):
            raise ValidationError("only https URLs can be opened")
        ok, out = self._started(self._am("start", "-a", "android.intent.action.VIEW", "-d", url))
        return ToolResult(ok, out, error=None if ok else out, status="ok" if ok else "error",
                          evidence={"intent": "VIEW", "url": url, "am_output": out})

    def do_launch_app(self, args, ctx) -> ToolResult:
        (pkg,) = require(args, "package")
        if not isinstance(pkg, str) or not _PKG.match(pkg):
            raise ValidationError("invalid package name")
        if BLOCKED_PACKAGES.search(pkg):
            raise PermissionDenied("banking and payment apps are never opened by agents (ULTRON safety rule)")
        r = subprocess.run(["am", "start", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER",
                            "-p", pkg], capture_output=True, text=True, timeout=20)
        ok, out = self._started(r)
        return ToolResult(ok, out, error=None if ok else out, status="ok" if ok else "error",
                          evidence={"package": pkg, "am_output": out})

    def do_notify(self, args, ctx) -> ToolResult:
        title, text = require(args, "title", "text")
        tn = shutil.which("termux-notification")
        if not tn:
            return ToolResult(False, error="termux-notification is not installed (pkg install termux-api)",
                              status="unavailable")
        r = subprocess.run([tn, "--title", check_text(title, "title", 100), "--content", check_text(text, "text", 500)],
                           capture_output=True, text=True, timeout=20)
        ok = r.returncode == 0
        return ToolResult(ok, "posted" if ok else r.stderr, error=None if ok else r.stderr[-300:],
                          status="ok" if ok else "error")


class AutomationTool(Tool):
    """Recurring objectives. The worker submits a due automation as a new task (with an idempotency key per run)."""
    name = "automation"
    description = "Schedule, list and cancel recurring objectives for the current project."
    actions = {"schedule": "medium", "list": "low", "cancel": "medium"}

    def do_schedule(self, args, ctx: ToolContext) -> ToolResult:
        objective, every_s = require(args, "objective", "every_s")
        objective = check_text(objective, "objective", 4000)
        every_s = float(every_s)
        if every_s < 60:
            raise ValidationError("automations run at most once a minute")
        aid = uuid.uuid4().hex[:10]
        conn = ctx.services.conn
        with db.tx(conn):
            n = conn.execute("SELECT COUNT(*) c FROM automations WHERE project_id=? AND enabled=1",
                             (ctx.project_id,)).fetchone()["c"]
            if n >= 20:
                raise PermissionDenied("at most 20 active automations per project")
            conn.execute("INSERT INTO automations(id, project_id, objective, every_s, next_run_at, max_runs, created_by,"
                         " created_at) VALUES (?,?,?,?,?,?,?,?)",
                         (aid, ctx.project_id, objective, every_s, time.time() + float(args.get("delay_s", every_s)),
                          int(args.get("max_runs", 100)), ctx.agent, time.time()))
        return ToolResult(True, {"automation_id": aid}, evidence={"automation_id": aid})

    def do_list(self, args, ctx) -> ToolResult:
        rows = ctx.services.conn.execute("SELECT id, objective, every_s, next_run_at, runs, max_runs, enabled"
                                         " FROM automations WHERE project_id=? ORDER BY created_at", (ctx.project_id,))
        return ToolResult(True, [dict(r) for r in rows])

    def do_cancel(self, args, ctx) -> ToolResult:
        (aid,) = require(args, "automation_id")
        with db.tx(ctx.services.conn):
            n = ctx.services.conn.execute("UPDATE automations SET enabled=0 WHERE id=? AND project_id=?",
                                          (aid, ctx.project_id)).rowcount
        return ToolResult(n > 0, {"cancelled": n}, error=None if n else "no such automation",
                          status="ok" if n else "error", evidence={"cancelled": n})
