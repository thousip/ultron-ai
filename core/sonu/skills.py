"""Installable skills: a named plan template with a trigger, written as JSON. Discovery = the files in skills/.

    {"name": "daily_note", "description": "...", "trigger": "^daily note (?P<text>.+)$",
     "steps": [{"id": "a", "agent": "file", "title": "Write", "actions": [
         {"tool": "files", "action": "write", "args": {"path": "daily/{text_slug}.md", "content": "{text}"}}]}],
     "checks": [{"type": "file_exists", "path": "daily/{text_slug}.md"}]}

"{group}" and "{group_slug}" in any string are filled from the trigger's named groups.
Install -> 'proposed'; evaluate (plan validation with an example + the regression suite) -> 'tested';
only the user activates. A skill gets no permissions of its own: its steps run under the named agents, so the
plan validator refuses any action those agents aren't already allowed.
"""
from __future__ import annotations

import json
import re
import time
from pathlib import Path

from . import db
from .planner import PlanError, slug
from .security import PermissionDenied, ValidationError

SKILLS_DIR = Path(__file__).resolve().parent.parent / "skills"
_NAME = re.compile(r"^[a-z][a-z0-9_]{1,39}$")


def discover(directory: Path = SKILLS_DIR) -> list[Path]:
    return sorted(directory.glob("*.json")) if directory.exists() else []


def _check(defn: dict) -> dict:
    if not isinstance(defn, dict):
        raise ValidationError("a skill is a JSON object")
    for k in ("name", "description", "trigger", "steps", "checks", "example"):
        if k not in defn:
            raise ValidationError(f"skill is missing '{k}'")
    if not _NAME.match(defn["name"]):
        raise ValidationError("skill names are lower-case words with _")
    if len(defn["trigger"]) > 300 or not defn["trigger"].startswith("^") or not defn["trigger"].endswith("$"):
        raise ValidationError("trigger must be an anchored regex (^...$) of at most 300 characters")
    forbidden = {"permissions", "grant", "secrets", "allowlist", "shell_allow", "http_allow"}
    if forbidden & set(json.dumps(defn).lower().replace('"', " ").split()):
        raise PermissionDenied("a skill may not mention permissions, secrets or allowlists")
    re.compile(defn["trigger"])
    return defn


def fill(value, groups: dict):
    if isinstance(value, str):
        return re.sub(r"\{(\w+)\}", lambda m: _group(groups, m.group(1)), value)
    if isinstance(value, list):
        return [fill(v, groups) for v in value]
    if isinstance(value, dict):
        return {k: fill(v, groups) for k, v in value.items()}
    return value


def _group(groups, name):
    if name.endswith("_slug") and name[:-5] in groups:
        return slug(groups[name[:-5]] or "")
    if name in groups:
        return groups[name] or ""
    raise PlanError(f"skill template uses unknown field {{{name}}}")


class SkillStore:
    def __init__(self, rt):
        self.rt = rt
        self.conn = rt.conn

    def install(self, path_or_defn, source: str = "installed") -> int:
        defn = _check(json.loads(Path(path_or_defn).read_text()) if not isinstance(path_or_defn, dict) else path_or_defn)
        defn = {**defn, "kind": "plan"}
        with db.tx(self.conn):
            same = self.conn.execute("SELECT id FROM skills WHERE name=? AND definition_json=?",
                                     (defn["name"], json.dumps(defn, sort_keys=True))).fetchone()
            if same:
                return same["id"]
            v = (self.conn.execute("SELECT MAX(version) v FROM skills WHERE name=?", (defn["name"],)).fetchone()["v"]
                 or 0) + 1
            cur = self.conn.execute(
                "INSERT INTO skills(name, version, description, definition_json, status, source, created_at)"
                " VALUES (?,?,?,?, 'proposed', ?, ?)",
                (defn["name"], v, defn["description"][:500], json.dumps(defn, sort_keys=True), source, time.time()))
        self.rt.audit.record("user", "skill.install", f"{defn['name']}@{v}", "info", None, {"source": source})
        return cur.lastrowid

    def build(self, defn: dict, text: str) -> dict | None:
        m = re.match(defn["trigger"], text, re.I | re.S)
        if not m:
            return None
        groups = m.groupdict()
        return {"intent": f"skill:{defn['name']}", "strategy": f"skill:{defn['name']}",
                "steps": fill(defn["steps"], groups), "checks": fill(defn["checks"], groups), "source": "skill"}

    def check_plan(self, skill_id: int) -> None:
        """Validates the skill's plan for its example objective (part of evaluate before activation)."""
        row = self.conn.execute("SELECT definition_json FROM skills WHERE id=?", (skill_id,)).fetchone()
        defn = json.loads(row["definition_json"])
        plan = self.build(defn, defn["example"])
        if plan is None:
            raise PlanError("the skill's example doesn't match its trigger")
        self.rt.planner.validate(plan)

    def active_plan(self, text: str) -> dict | None:
        for r in self.conn.execute("SELECT definition_json FROM skills WHERE status='active' ORDER BY name"):
            defn = json.loads(r["definition_json"])
            if defn.get("kind") == "plan":
                plan = self.build(defn, text)
                if plan:
                    return plan
        return None
