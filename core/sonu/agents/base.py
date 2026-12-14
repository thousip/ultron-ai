"""Agent model, catalogue and registry (built-in and dynamic agents)."""
from __future__ import annotations

import json
import re
import time
from dataclasses import dataclass, field

from .. import db
from ..security import PermissionDenied, ValidationError
from ..tools.base import ToolContext, ToolResult


@dataclass
class AgentSpec:
    name: str
    role: str
    description: str
    inputs: str
    outputs: str
    permissions: list[tuple[str, str]]              # (tool, action); '*' = every action of that tool
    kind: str = "builtin"
    config: dict = field(default_factory=dict)


class StepFailed(Exception):
    def __init__(self, message: str, retryable: bool = True):
        super().__init__(message)
        self.retryable = retryable


class Agent:
    """Executes one subtask. Default behaviour: run the step's action list through the tool registry, saving a
    checkpoint after every action so a retried or resumed attempt continues where the last one stopped."""

    def __init__(self, spec: AgentSpec):
        self.spec = spec

    @property
    def name(self) -> str:
        return self.spec.name

    def perform(self, subtask, rt, ctx: ToolContext, hooks) -> dict:
        actions = subtask.input.get("actions", [])
        if not isinstance(actions, list) or not actions:
            raise StepFailed("step has no actions", retryable=False)
        state = hooks.resume() or {"done": []}
        done: list = state["done"]
        for i, act in enumerate(actions):
            if i < len(done):
                continue  # finished before a crash/retry: never repeat a completed action
            hooks.check_cancelled()
            args = resolve_refs(act.get("args", {}), rt, subtask)
            res = rt.tools.invoke(act["tool"], act["action"], args, ctx, timeout_s=act.get("timeout_s", 60))
            if not res.ok:
                retryable = res.status in ("error", "timeout") and not act.get("no_retry")
                raise StepFailed(f"{act['tool']}.{act['action']} failed ({res.status}): {res.error}",
                                 retryable=retryable and res.status != "denied")
            done.append(summarise(act, res))
            hooks.checkpoint({"done": done})
        return {"actions": done, "summary": f"{len(done)} action(s) completed"}


def summarise(act: dict, res: ToolResult) -> dict:
    out = res.output
    if isinstance(out, str) and len(out) > 4000:
        out = out[:4000] + "…"
    return {"tool": act["tool"], "action": act["action"], "output": out, "evidence": res.evidence,
            "untrusted": res.untrusted}


_REF = "$from"


def resolve_refs(value, rt, subtask):
    """{"$from": "s1", "path": "summary"} is replaced by that field of step s1's result (same task only)."""
    if isinstance(value, dict):
        if _REF in value:
            src = rt.conn.execute("SELECT result_json, status FROM subtasks WHERE task_id=? AND json_extract(input_json,"
                                  " '$.step_id')=? ORDER BY seq DESC LIMIT 1", (subtask.task_id, value[_REF])).fetchone()
            if not src or src["status"] != "succeeded":
                raise StepFailed(f"input from step {value[_REF]} isn't available", retryable=False)
            cur = json.loads(src["result_json"])
            for part in str(value.get("path", "")).split("."):
                if not part:
                    continue
                cur = cur[int(part)] if isinstance(cur, list) else cur.get(part) if isinstance(cur, dict) else None
            if cur is None:
                raise StepFailed(f"step {value[_REF]} has no '{value.get('path')}'", retryable=False)
            return cur
        return {k: resolve_refs(v, rt, subtask) for k, v in value.items()}
    if isinstance(value, list):
        return [resolve_refs(v, rt, subtask) for v in value]
    return value


_NAME = re.compile(r"^[a-z][a-z0-9_]{1,39}$")


class AgentRegistry:
    """Agents live in the `agents` table (+ versioned `agent_configs`); their permissions in `permissions`.
    The Python class that runs an agent is looked up by name; dynamic agents use the generic Agent."""

    def __init__(self, rt):
        self.rt = rt
        self.classes: dict[str, type[Agent]] = {}
        self.specs: dict[str, AgentSpec] = {}

    def register(self, spec: AgentSpec, cls: type[Agent] = Agent, created_by: str = "system") -> None:
        if not _NAME.match(spec.name):
            raise ValidationError("agent names are lower-case letters, digits and _")
        conn = self.rt.conn
        with db.tx(conn):
            conn.execute(
                "INSERT INTO agents(name, kind, role, description, created_by, created_at) VALUES (?,?,?,?,?,?)"
                " ON CONFLICT(name) DO UPDATE SET role=excluded.role, description=excluded.description",
                (spec.name, spec.kind, spec.role, spec.description, created_by, time.time()))
            cfg = json.dumps({"inputs": spec.inputs, "outputs": spec.outputs, **spec.config}, sort_keys=True)
            cur = conn.execute("SELECT version, config_json FROM agent_configs WHERE agent=? AND active=1",
                               (spec.name,)).fetchone()
            if not cur or cur["config_json"] != cfg:
                v = (conn.execute("SELECT MAX(version) v FROM agent_configs WHERE agent=?", (spec.name,))
                     .fetchone()["v"] or 0) + 1
                conn.execute("UPDATE agent_configs SET active=0 WHERE agent=?", (spec.name,))
                conn.execute("INSERT INTO agent_configs(agent, version, config_json, active, created_at)"
                             " VALUES (?,?,?,1,?)", (spec.name, v, cfg, time.time()))
        if spec.kind == "builtin":
            for tool, action in spec.permissions:
                if not self.rt.permissions.allowed(spec.name, tool, action, None):
                    self.rt.permissions.grant(spec.name, tool, action, "system")
        self.classes[spec.name] = cls
        self.specs[spec.name] = spec

    def create_dynamic(self, name: str, role: str, description: str, permissions: list[tuple[str, str]],
                       based_on: str, requested_by: str) -> AgentSpec:
        """A new specialist made at run time. It can only receive a SUBSET of an existing agent's permissions
        (no privilege escalation); the grant is made by the system and audited."""
        if based_on not in self.specs:
            raise ValidationError(f"unknown base agent '{based_on}'")
        if name in self.specs:
            raise ValidationError(f"agent '{name}' already exists")
        for tool, action in permissions:
            if not self.rt.permissions.allowed(based_on, tool, action, None):
                self.rt.audit.record(requested_by, "agent.create", name, "deny", None,
                                     {"reason": f"{based_on} lacks {tool}.{action}"})
                raise PermissionDenied(f"'{based_on}' doesn't have {tool}.{action}, so '{name}' can't get it")
        spec = AgentSpec(name, role, description, self.specs[based_on].inputs, self.specs[based_on].outputs,
                         list(permissions), kind="dynamic", config={"based_on": based_on})
        self.register(spec, self.classes.get(based_on, Agent), created_by=requested_by)
        for tool, action in permissions:
            self.rt.permissions.grant(name, tool, action, "system")
        self.rt.audit.record(requested_by, "agent.create", name, "allow", None,
                             {"based_on": based_on, "permissions": permissions})
        return spec

    def load_dynamic(self) -> int:
        """Re-creates dynamic agents from the database after a restart."""
        n = 0
        for r in self.rt.conn.execute("SELECT a.name, a.role, a.description, c.config_json FROM agents a JOIN"
                                      " agent_configs c ON c.agent = a.name AND c.active = 1 WHERE a.kind='dynamic'"):
            if r["name"] in self.specs:
                continue
            cfg = json.loads(r["config_json"])
            base = cfg.get("based_on", "")
            perms = [(p["tool"], p["action"]) for p in self.rt.conn.execute(
                "SELECT tool, action FROM permissions WHERE agent=?", (r["name"],))]
            self.specs[r["name"]] = AgentSpec(r["name"], r["role"], r["description"], cfg.get("inputs", ""),
                                              cfg.get("outputs", ""), perms, "dynamic", cfg)
            self.classes[r["name"]] = self.classes.get(base, Agent)
            n += 1
        return n

    def get(self, name: str) -> Agent:
        if name not in self.specs:
            raise ValidationError(f"unknown agent '{name}'")
        row = self.rt.conn.execute("SELECT enabled FROM agents WHERE name=?", (name,)).fetchone()
        if not row or not row["enabled"]:
            raise PermissionDenied(f"agent '{name}' is disabled")
        return self.classes[name](self.specs[name])

    def capable(self, needs: list[tuple[str, str]], exclude: set[str] = frozenset()) -> list[str]:
        """Agents holding every (tool, action) in `needs` — used for delegation and reassignment."""
        out = []
        for name in self.specs:
            if name in exclude:
                continue
            if all(self.rt.permissions.allowed(name, t, a, None) for t, a in needs):
                out.append(name)
        return out
