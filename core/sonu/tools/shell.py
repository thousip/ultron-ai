"""Runs allow-listed programs inside the project workspace.

Controls (all enforced here, not by convention):
- argv list only; never a shell, so no pipes, redirections or command substitution.
- program must be on the allowlist (config `shell_allow`); absolute paths and path tricks are refused.
- cwd = project workspace; environment scrubbed to PATH/LANG/HOME (secrets are not inherited).
- CPU, memory, file-size and process limits (RLIMIT_*), wall-clock timeout, output cap.
- Arguments that are absolute paths outside the workspace, or '..' escapes, are refused.
- If bubblewrap is present AND a self-test proves it isolates (it does NOT under proot on Android), the program
  also runs with a read-only root, no network and only the workspace writable. Otherwise this is a process-level
  sandbox, not a container: the status reports which one is in force.
"""
from __future__ import annotations

import os
import resource
import shutil
import subprocess
import tempfile
from functools import lru_cache
from pathlib import Path

from ..security import PermissionDenied, ValidationError
from .base import Tool, ToolContext, ToolResult, require

DEFAULT_ALLOW = ["python3", "ls", "cat", "echo", "grep", "wc", "head", "tail", "sort", "diff", "true", "false",
                 "sha256sum", "date", "uname"]
MAX_OUTPUT = 64 * 1024
FORBIDDEN_ARGS = {"-rf", "--no-preserve-root"}


def bwrap_args(ws: str) -> list[str]:
    """The sandbox layout. Order matters: later mounts cover earlier ones, so /tmp is replaced BEFORE the workspace
    (which may itself live under /tmp) is bound writable."""
    return ["bwrap", "--ro-bind", "/", "/", "--dev", "/dev", "--proc", "/proc", "--tmpfs", "/tmp",
            "--bind", ws, ws, "--unshare-net", "--die-with-parent", "--chdir", ws]


@lru_cache(maxsize=1)
def bwrap_isolates() -> bool:
    """True only if bubblewrap, with the exact layout used for real runs, lets a program write inside the workspace
    AND stops it writing outside. (Under proot on Android it runs but isolates nothing, so this is False there.)"""
    if not shutil.which("bwrap"):
        return False
    try:
        with tempfile.TemporaryDirectory() as inside, tempfile.TemporaryDirectory(dir=os.path.expanduser("~")) as outside:
            probe_out, probe_in = Path(outside) / "escape", Path(inside) / "ok"
            subprocess.run([*bwrap_args(inside), "sh", "-c", f"echo x > {probe_in}; echo x > {probe_out}"],
                           capture_output=True, timeout=10)
            return probe_in.exists() and not probe_out.exists()
    except Exception:
        return False


def sandbox_mode() -> str:
    return "bubblewrap (read-only root, no network)" if bwrap_isolates() else "process limits only (no container)"


def _limits(cpu_s: int, mem_mb: int):
    def apply():
        resource.setrlimit(resource.RLIMIT_CPU, (cpu_s, cpu_s))
        resource.setrlimit(resource.RLIMIT_FSIZE, (50 * 1024 * 1024, 50 * 1024 * 1024))
        try:
            resource.setrlimit(resource.RLIMIT_AS, (mem_mb * 1024 * 1024, mem_mb * 1024 * 1024))
        except (ValueError, OSError):
            pass
        resource.setrlimit(resource.RLIMIT_NPROC, (256, 256))
        os.setsid()
    return apply


class ShellTool(Tool):
    name = "shell"
    description = "Run an allow-listed program (argv, no shell) in the project workspace with limits."
    actions = {"run": "high"}

    def do_run(self, args, ctx: ToolContext) -> ToolResult:
        (argv,) = require(args, "argv")
        if not isinstance(argv, list) or not argv or not all(isinstance(a, str) for a in argv) or len(argv) > 64:
            raise ValidationError("argv must be a non-empty list of strings")
        allow = ctx.config.get("shell_allow", DEFAULT_ALLOW)
        prog = argv[0]
        if "/" in prog or prog not in allow:
            raise PermissionDenied(f"program '{prog}' is not on the allowlist")
        ws = ctx.workspace.resolve()
        for a in argv[1:]:
            if a in FORBIDDEN_ARGS or "\x00" in a:
                raise PermissionDenied(f"argument '{a}' is not allowed")
            if a.startswith("/") or a.startswith("~"):
                p = Path(os.path.expanduser(a)).resolve()
                if p != ws and ws not in p.parents:
                    raise PermissionDenied("arguments may not point outside the workspace")
            if ".." in Path(a).parts:
                raise PermissionDenied("'..' is not allowed in arguments")
        exe = shutil.which(prog)
        if not exe:
            return ToolResult(False, error=f"'{prog}' is not installed", status="unavailable")
        timeout = float(args.get("timeout_s", 60))
        timeout = max(1.0, min(timeout, 600.0))
        env = {"PATH": os.environ.get("PATH", "/usr/bin:/bin"), "LANG": "C.UTF-8", "HOME": str(ws),
               "PYTHONDONTWRITEBYTECODE": "1"}
        cmd = [exe, *argv[1:]]
        if bwrap_isolates():
            cmd = [*bwrap_args(str(ws)), *cmd]
        try:
            p = subprocess.run(cmd, cwd=ws, env=env, capture_output=True, timeout=timeout, stdin=subprocess.DEVNULL,
                               preexec_fn=_limits(int(timeout) + 1, int(ctx.config.get("shell_mem_mb", 1024))))
        except subprocess.TimeoutExpired:
            return ToolResult(False, error=f"timed out after {timeout:.0f}s", status="timeout")
        out = p.stdout[:MAX_OUTPUT].decode("utf-8", "replace")
        err = p.stderr[:MAX_OUTPUT // 4].decode("utf-8", "replace")
        result = {"exit_code": p.returncode, "stdout": out, "stderr": err, "sandbox": sandbox_mode()}
        ok = p.returncode == 0
        return ToolResult(ok, result, error=None if ok else f"exit code {p.returncode}: {err[-500:]}",
                          status="ok" if ok else "error", untrusted=True,
                          evidence={"exit_code": p.returncode, "argv": argv})
