"""Git inside the project workspace. No push, no force, no history rewriting, no branch deletion."""
from __future__ import annotations

import os
import shutil
import subprocess

from ..security import PermissionDenied, ValidationError, safe_path
from .base import Tool, ToolContext, ToolResult, require


class GitTool(Tool):
    name = "git"
    description = "Local git in the project workspace: init, status, log, diff, add, commit (no push/force)."
    actions = {"status": "low", "log": "low", "diff": "low", "init": "medium", "add": "medium", "commit": "medium"}

    def available(self):
        return (True, None) if shutil.which("git") else (False, "git is not installed")

    def _git(self, ctx: ToolContext, *args: str, timeout: float = 30) -> subprocess.CompletedProcess:
        env = {"PATH": os.environ.get("PATH", "/usr/bin:/bin"), "HOME": str(ctx.workspace), "LANG": "C.UTF-8",
               "GIT_TERMINAL_PROMPT": "0", "GIT_CONFIG_NOSYSTEM": "1",
               "GIT_AUTHOR_NAME": "SONU", "GIT_AUTHOR_EMAIL": "sonu@localhost",
               "GIT_COMMITTER_NAME": "SONU", "GIT_COMMITTER_EMAIL": "sonu@localhost"}
        return subprocess.run(["git", "-c", "core.hooksPath=/dev/null", "-c", "safe.directory=*", *args],
                              cwd=ctx.workspace, env=env, capture_output=True, text=True, timeout=timeout)

    def _inside_repo(self, ctx) -> bool:
        """The workspace itself must be the repository root (never a parent repo such as SONU's own code)."""
        r = self._git(ctx, "rev-parse", "--show-toplevel")
        return r.returncode == 0 and os.path.realpath(r.stdout.strip()) == os.path.realpath(ctx.workspace)

    def _result(self, r, evidence=None) -> ToolResult:
        ok = r.returncode == 0
        return ToolResult(ok, r.stdout[-20000:], error=None if ok else r.stderr.strip()[-1000:],
                          status="ok" if ok else "error", untrusted=True, evidence=evidence or {})

    def do_init(self, args, ctx) -> ToolResult:
        if (ctx.workspace / ".git").exists():
            return ToolResult(True, "already a repository", evidence={"repo": True})
        r = self._git(ctx, "init", "-q", "-b", "main")
        return self._result(r, {"repo": r.returncode == 0})

    def _need_repo(self, ctx):
        if not self._inside_repo(ctx):
            raise PermissionDenied("the project workspace is not its own git repository (run git.init first)")

    def do_status(self, args, ctx) -> ToolResult:
        self._need_repo(ctx)
        return self._result(self._git(ctx, "status", "--porcelain=v1", "-b"))

    def do_log(self, args, ctx) -> ToolResult:
        self._need_repo(ctx)
        n = max(1, min(int(args.get("n", 10)), 100))
        return self._result(self._git(ctx, "log", f"-{n}", "--format=%h %s"))

    def do_diff(self, args, ctx) -> ToolResult:
        self._need_repo(ctx)
        return self._result(self._git(ctx, "diff", "--stat", *(["--cached"] if args.get("staged") else [])))

    def do_add(self, args, ctx) -> ToolResult:
        self._need_repo(ctx)
        (paths,) = require(args, "paths")
        if not isinstance(paths, list) or not paths:
            raise ValidationError("paths must be a non-empty list")
        for p in paths:
            safe_path(ctx.workspace, p)
            if p.startswith("-"):
                raise PermissionDenied("options are not allowed in paths")
        return self._result(self._git(ctx, "add", "--", *paths), {"paths": paths})

    def do_commit(self, args, ctx) -> ToolResult:
        self._need_repo(ctx)
        (message,) = require(args, "message")
        if not isinstance(message, str) or not message.strip() or len(message) > 2000:
            raise ValidationError("commit message must be 1-2000 characters")
        r = self._git(ctx, "commit", "-q", "-m", message)
        if r.returncode != 0:
            return self._result(r)
        head = self._git(ctx, "rev-parse", "HEAD").stdout.strip()
        return ToolResult(True, {"commit": head}, evidence={"commit": head})
