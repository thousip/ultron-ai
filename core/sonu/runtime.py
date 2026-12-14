"""Wires every component together. One Runtime per process; all state lives in the SQLite database."""
from __future__ import annotations

import json
import os
import platform
import shutil
import time
import uuid
from pathlib import Path

from . import db
from .agents import CATALOGUE, SPECIAL, AgentRegistry
from .learning import Learning
from .memory import MemoryStore
from .messaging import MessageBus
from .observability import NULL_LOGGER, Logger, Metrics, Tracer
from .orchestrator import Orchestrator
from .planner import Planner
from .queue import TaskQueue
from .security import Audit, Permissions, SecretStore, ValidationError, check_text
from .tools import ToolRegistry, builtin_tools
from .tools.base import ToolContext

DEFAULT_HOME = Path(os.environ.get("SONU_HOME", Path.home() / ".sonu"))


def detect_runtime() -> dict:
    """Automatic runtime selection: what this machine is and which optional capabilities it has."""
    from .tools.shell import sandbox_mode
    android = bool(os.environ.get("TERMUX_VERSION") or os.path.exists("/data/data/com.termux") or shutil.which("am"))
    cloud = bool(os.environ.get("GITHUB_ACTIONS") or os.environ.get("CODESPACES") or os.environ.get("SONU_CLOUD"))
    kind = "cloud" if cloud else ("android-termux" if android else "linux")
    return {"kind": kind, "host": platform.node(), "python": platform.python_version(), "cpus": os.cpu_count(),
            "sandbox": sandbox_mode(), "android_control": os.environ.get("SONU_ANDROID") == "1" and android,
            "llm": bool(os.environ.get("GEMINI_API_KEY"))}


class Runtime:
    def __init__(self, home: str | os.PathLike | None = None, db_path: str | None = None, config: dict | None = None,
                 logger: Logger | None = None, environ: dict | None = None):
        self.home = Path(home or DEFAULT_HOME)
        self.home.mkdir(parents=True, exist_ok=True)
        self.db_path = db_path or str(self.home / "sonu.db")
        self.conn = db.open_db(self.db_path)
        self.config = {**_load_config(self.home), **(config or {})}
        self.logger = logger or NULL_LOGGER
        self.secrets = SecretStore(self.home / "secrets.env", environ)
        self.audit = Audit(self.conn)
        self.permissions = Permissions(self.conn, self.audit)
        self.metrics = Metrics(self.conn)
        self.tracer = Tracer(self.conn)
        self.memory = MemoryStore(self.conn)
        self.queue = TaskQueue(self.conn)
        self.bus = MessageBus(self.conn)
        self.tools = ToolRegistry(self.conn, self.permissions, self.audit, self.metrics, self.logger)
        for t in builtin_tools(self.secrets):
            self.tools.register(t)
        self.agents = AgentRegistry(self)
        for spec in CATALOGUE:
            self.agents.register(spec, SPECIAL.get(spec.name, __import__("sonu.agents", fromlist=["Agent"]).Agent))
        self.agents.load_dynamic()
        self.learning = Learning(self)
        self.planner = Planner(self)
        self.orchestrator = Orchestrator(self)

    # ------------------------------------------------------------------ projects

    def create_project(self, name: str, workspace: str | None = None) -> str:
        name = check_text(name, "project name", 80)
        r = self.conn.execute("SELECT id FROM projects WHERE name=?", (name,)).fetchone()
        if r:
            return r["id"]
        pid = uuid.uuid4().hex[:10]
        ws = Path(workspace) if workspace else self.home / "workspaces" / pid
        ws.mkdir(parents=True, exist_ok=True)
        with db.tx(self.conn):
            self.conn.execute("INSERT INTO projects(id, name, workspace, created_at) VALUES (?,?,?,?)",
                              (pid, name, str(ws.resolve()), time.time()))
        self.audit.record("user", "project.create", pid, "info", pid, {"name": name})
        return pid

    def project(self, ref: str) -> dict:
        r = self.conn.execute("SELECT * FROM projects WHERE id=? OR name=?", (ref, ref)).fetchone()
        if not r:
            raise ValidationError(f"no project '{ref}'")
        return dict(r)

    def projects(self) -> list[dict]:
        return [dict(r) for r in self.conn.execute("SELECT * FROM projects ORDER BY created_at")]

    def context_for(self, project_id: str, agent: str, subtask_id: str | None = None,
                    trace_id: str | None = None) -> ToolContext:
        p = self.project(project_id)
        return ToolContext(project_id=p["id"], workspace=Path(p["workspace"]), agent=agent, subtask_id=subtask_id,
                           trace_id=trace_id, config=self.config, services=self)

    def close(self) -> None:
        self.conn.close()


def _load_config(home: Path) -> dict:
    f = home / "config.json"
    if not f.exists():
        return {}
    cfg = json.loads(f.read_text())
    if not isinstance(cfg, dict):
        raise ValidationError("config.json must be an object")
    return cfg
