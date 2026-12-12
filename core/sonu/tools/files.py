"""Files inside the project workspace only. Nothing is ever deleted; an overwrite keeps the old file in .sonu-trash/."""
from __future__ import annotations

import hashlib
import shutil
import time

from ..security import PermissionDenied, ValidationError, safe_path
from .base import Tool, ToolContext, ToolResult, require

MAX_READ = 512 * 1024
MAX_WRITE = 2 * 1024 * 1024
TRASH = ".sonu-trash"


def sha256(path) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


class FilesTool(Tool):
    name = "files"
    description = "Read, write, list and inspect files inside the project workspace (never outside, never delete)."
    actions = {"read": "low", "list": "low", "stat": "low", "exists": "low", "write": "medium", "mkdir": "medium",
               "move": "medium"}

    def do_read(self, args, ctx: ToolContext) -> ToolResult:
        (path,) = require(args, "path")
        p = safe_path(ctx.workspace, path)
        if not p.is_file():
            return ToolResult(False, error=f"{path} is not a file", status="error")
        if p.stat().st_size > MAX_READ:
            return ToolResult(False, error=f"{path} is larger than {MAX_READ} bytes", status="error")
        text = p.read_text(encoding="utf-8", errors="replace")
        # File contents are data: a file may have been written by someone else or downloaded.
        return ToolResult(True, text, untrusted=True, evidence={"path": path, "sha256": sha256(p)})

    def do_list(self, args, ctx) -> ToolResult:
        p = safe_path(ctx.workspace, args.get("path", "."))
        if not p.is_dir():
            return ToolResult(False, error="not a folder", status="error")
        items = []
        for c in sorted(p.iterdir())[:500]:
            if c.name == TRASH:
                continue
            items.append({"name": c.name, "dir": c.is_dir(), "size": c.stat().st_size if c.is_file() else None})
        return ToolResult(True, items, untrusted=True)

    def do_stat(self, args, ctx) -> ToolResult:
        (path,) = require(args, "path")
        p = safe_path(ctx.workspace, path)
        if not p.exists():
            return ToolResult(False, error=f"{path} doesn't exist", status="error")
        st = p.stat()
        out = {"path": path, "dir": p.is_dir(), "size": st.st_size, "modified": st.st_mtime}
        if p.is_file():
            out["sha256"] = sha256(p)
        return ToolResult(True, out, evidence=out)

    def do_exists(self, args, ctx) -> ToolResult:
        (path,) = require(args, "path")
        return ToolResult(True, safe_path(ctx.workspace, path).exists())

    def do_write(self, args, ctx) -> ToolResult:
        path, content = require(args, "path", "content")
        if not isinstance(content, str):
            raise ValidationError("content must be text")
        data = content.encode("utf-8")
        if len(data) > MAX_WRITE:
            raise ValidationError("content is too large")
        p = safe_path(ctx.workspace, path)
        if TRASH in p.parts:
            raise PermissionDenied("the trash folder is read-only")
        backup = None
        if p.exists():
            if not args.get("overwrite"):
                return ToolResult(False, error=f"{path} exists; pass overwrite=true to replace it (a backup is kept)",
                                  status="error")
            if p.is_dir():
                return ToolResult(False, error=f"{path} is a folder", status="error")
            backup = self._trash(ctx, p)
        p.parent.mkdir(parents=True, exist_ok=True)
        tmp = p.with_name(p.name + ".sonu-tmp")
        tmp.write_bytes(data)
        tmp.replace(p)  # atomic on the same filesystem: never a half-written file
        digest = hashlib.sha256(data).hexdigest()
        return ToolResult(True, {"path": path, "bytes": len(data), "backup": backup},
                          evidence={"path": path, "sha256": digest, "bytes": len(data)})

    def do_mkdir(self, args, ctx) -> ToolResult:
        (path,) = require(args, "path")
        p = safe_path(ctx.workspace, path)
        p.mkdir(parents=True, exist_ok=True)
        return ToolResult(True, {"path": path}, evidence={"path": path})

    def do_move(self, args, ctx) -> ToolResult:
        src, dst = require(args, "src", "dst")
        s, d = safe_path(ctx.workspace, src), safe_path(ctx.workspace, dst)
        if not s.exists():
            return ToolResult(False, error=f"{src} doesn't exist", status="error")
        if d.exists():
            return ToolResult(False, error=f"{dst} already exists (moves never overwrite)", status="error")
        d.parent.mkdir(parents=True, exist_ok=True)
        shutil.move(str(s), str(d))
        return ToolResult(True, {"src": src, "dst": dst}, evidence={"path": dst})

    @staticmethod
    def _trash(ctx, p) -> str:
        rel = p.relative_to(ctx.workspace.resolve())
        dest = ctx.workspace.resolve() / TRASH / f"{rel.as_posix().replace('/', '__')}.{int(time.time() * 1000)}"
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(p, dest)
        return str(dest.relative_to(ctx.workspace.resolve()))
