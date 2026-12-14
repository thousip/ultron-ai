"""UNDERSTAND + PLAN. Deterministic templates first (D19: the same words always give the same plan); an optional
LLM planner only for objectives no template understands, and only if switched on. Any plan, from either source,
passes the same validator: known agents, actions the agent is permitted to use, at most 12 steps, an acyclic
dependency graph and at least one verification check."""
from __future__ import annotations

import hashlib
import json
import re
import shlex

from .security import Untrusted, ValidationError
from .verify import validate_checks

MAX_STEPS = 12


class PlanError(Exception):
    pass


def slug(text: str, n: int = 40) -> str:
    s = re.sub(r"[^a-z0-9]+", "-", text.lower()).strip("-")
    return (s[:n].rstrip("-") or "item")


def _unquote(s: str) -> str:
    s = s.strip()
    if len(s) >= 2 and s[0] == s[-1] and s[0] in "\"'":
        return s[1:-1]
    return s


def _act(tool, action, **args):
    return {"tool": tool, "action": action, "args": args}


def _step(sid, agent, title, actions=None, depends_on=(), **extra):
    s = {"id": sid, "agent": agent, "title": title, "depends_on": list(depends_on)}
    if actions is not None:
        s["actions"] = actions
    s.update(extra)
    return s


# ------------------------------------------------------------------------------------------------ templates
# Each template: (intent name, regex, builder(match, prefix) -> (steps, checks)). Step ids get a prefix so the parts
# of a compound objective ("X then Y") never clash.

def _write_file(m, p):
    path, content = m["path"], _unquote(m["content"])
    return [_step(f"{p}w", "file", f"Write {path}", [_act("files", "write", path=path, content=content,
                                                          overwrite=True)])], \
        [{"type": "file_contains", "path": path, "text": content}]


def _read_file(m, p):
    return [_step(f"{p}r", "file", f"Read {m['path']}", [_act("files", "read", path=m["path"])])], \
        [{"type": "file_exists", "path": m["path"]}, {"type": "result_min", "step": f"{p}r", "path": "actions", "min": 1}]


def _list_files(m, p):
    path = m["path"] or "."
    return [_step(f"{p}l", "file", f"List {path}", [_act("files", "list", path=path)])], \
        [{"type": "result_min", "step": f"{p}l", "path": "actions", "min": 1}]


def _research(m, p):
    topic = _unquote(m["topic"]).rstrip("?.! ")
    s = slug(topic)
    steps = [
        _step(f"{p}a", "research", f"Research {topic}", topic=topic, max_sources=2),
        _step(f"{p}b", "file", "Save the research report",
              [_act("files", "write", path=f"research/{s}.md", content={"$from": f"{p}a", "path": "report"},
                    overwrite=True)], depends_on=[f"{p}a"]),
        _step(f"{p}c", "memory", "Remember the findings (as untrusted)",
              [_act("memory", "remember", key=f"research:{s}", content={"$from": f"{p}a", "path": "summary"},
                    kind="short", tags="research")], depends_on=[f"{p}a"]),
    ]
    checks = [{"type": "result_min", "step": f"{p}a", "path": "sources", "min": 1},
              {"type": "result_min", "step": f"{p}a", "path": "summary", "min": 40},
              {"type": "file_contains", "path": f"research/{s}.md", "text": "## Sources"},
              {"type": "memory_has", "key": f"research:{s}"}]
    return steps, checks


def _remember(m, p):
    fact = _unquote(m["fact"]).rstrip(". ")
    key = "fact:" + slug(" ".join(fact.split()[:6]))
    return [_step(f"{p}m", "memory", "Remember a fact",
                  [_act("memory", "remember", key=key, content=fact, kind="long", trusted=True, tags="fact")])], \
        [{"type": "memory_has", "key": key, "text": fact}]


def _recall(m, p):
    return [_step(f"{p}q", "memory", "Search memory", [_act("memory", "search", query=m["q"])])], \
        [{"type": "result_min", "step": f"{p}q", "path": "actions", "min": 1}]


def _python_script(m, p):
    name, text = m["name"], _unquote(m["text"])
    code = f"print({text!r})\n"
    test = (
        "import subprocess\nimport sys\nimport unittest\n\n\n"
        f"class Test{name.title().replace('_', '')}(unittest.TestCase):\n"
        "    def test_output(self):\n"
        f"        out = subprocess.run([sys.executable, {name + '.py'!r}], capture_output=True, text=True, check=True)\n"
        f"        self.assertEqual(out.stdout.strip(), {text!r})\n\n\n"
        "if __name__ == '__main__':\n    unittest.main()\n")
    steps = [
        _step(f"{p}c", "coding", f"Write {name}.py and its test",
              [_act("files", "write", path=f"{name}.py", content=code, overwrite=True),
               _act("files", "write", path=f"test_{name}.py", content=test, overwrite=True)]),
        _step(f"{p}t", "testing", f"Run test_{name}",
              [_act("shell", "run", argv=["python3", "-m", "unittest", "-q", f"test_{name}"])], depends_on=[f"{p}c"]),
    ]
    checks = [{"type": "file_contains", "path": f"{name}.py", "text": repr(text)},
              {"type": "command_succeeds", "argv": ["python3", f"{name}.py"]},
              {"type": "command_succeeds", "argv": ["python3", "-m", "unittest", "-q", f"test_{name}"]}]
    return steps, checks


def _run_tests(m, p):
    argv = ["python3", "-m", "unittest", "discover", "-q"]
    return [_step(f"{p}t", "testing", "Run the project's tests", [_act("shell", "run", argv=argv, timeout_s=300)])], \
        [{"type": "command_succeeds", "argv": argv, "timeout_s": 300}]


def _commit(m, p):
    msg = _unquote(m["msg"]) if m["msg"] else "SONU: save work"
    steps = [_step(f"{p}g", "coding", "Commit the workspace to git",
                   [_act("git", "init"), _act("git", "add", paths=["."]), _act("git", "commit", message=msg)])]
    return steps, [{"type": "git_committed", "message": msg}]


def _create_table(m, p):
    cols = [c.strip() for c in re.split(r",|\band\b", m["cols"]) if c.strip()]
    if not cols or not all(re.fullmatch(r"[A-Za-z_]\w*", c) for c in cols):
        raise PlanError("column names must be simple words")
    table = m["name"]
    sql = f'CREATE TABLE IF NOT EXISTS "{table}" (id INTEGER PRIMARY KEY, ' + ", ".join(f'"{c}" TEXT' for c in cols) + ")"
    return [_step(f"{p}d", "database", f"Create table {table}", [_act("database", "execute", sql=sql)])], \
        [{"type": "db_table_exists", "table": table}]


def _add_row(m, p):
    table = m["table"]
    pairs = [x.split("=", 1) for x in re.split(r",\s*", m["pairs"]) if "=" in x]
    if not pairs or not all(re.fullmatch(r"[A-Za-z_]\w*", k.strip()) for k, _ in pairs):
        raise PlanError("write the row as column=value, column=value")
    cols = [k.strip() for k, _ in pairs]
    vals = [_unquote(v) for _, v in pairs]
    sql = f'INSERT INTO "{table}" (' + ", ".join(f'"{c}"' for c in cols) + ") VALUES (" + ", ".join("?" * len(vals)) + ")"
    where = " AND ".join(f'"{c}" = ?' for c in cols)
    return [_step(f"{p}d", "database", f"Add a row to {table}", [_act("database", "execute", sql=sql, params=vals)])], \
        [{"type": "db_rows_min", "sql": f'SELECT COUNT(*) FROM "{table}" WHERE {where}', "params": vals, "min": 1}]


def _show_rows(m, p):
    t = m["table"]
    return [_step(f"{p}d", "database", f"Show rows of {t}", [_act("database", "query", sql=f'SELECT * FROM "{t}"')])], \
        [{"type": "db_table_exists", "table": t}]


def _schedule(m, p):
    unit = {"m": 60, "h": 3600, "d": 86400}[m["unit"][0].lower()]
    every = int(m["n"]) * unit
    obj = m["obj"].strip()
    return [_step(f"{p}s", "automation", f"Schedule: {obj}", [_act("automation", "schedule", objective=obj,
                                                                    every_s=every)])], \
        [{"type": "automation_exists", "objective": obj}]


def _open_url(m, p):
    return [_step(f"{p}o", "android", "Open the link on the phone", [_act("android", "open_url", url=m["url"])])], \
        [{"type": "android_reported", "step": f"{p}o"}]


def _launch_app(m, p):
    return [_step(f"{p}o", "android", f"Open {m['pkg']}", [_act("android", "launch_app", package=m["pkg"])])], \
        [{"type": "android_reported", "step": f"{p}o"}]


def _security(m, p):
    return [_step(f"{p}x", "security", "Security check",
                  [_act("guard", "verify_audit"), _act("guard", "scan_secrets")])], \
        [{"type": "audit_intact"}, {"type": "result_equals", "step": f"{p}x", "path": "actions.1.output.clean",
                                    "value": True}]


def _fetch(m, p):
    return [_step(f"{p}f", "browser", "Read the page", [_act("browser", "open", url=m["url"])])], \
        [{"type": "result_min", "step": f"{p}f", "path": "actions.0.output.text", "min": 1}]


def _run_command(m, p):
    argv = shlex.split(m["cmd"])
    return [_step(f"{p}r", "coding", f"Run {argv[0]}", [_act("shell", "run", argv=argv)])], \
        [{"type": "result_equals", "step": f"{p}r", "path": "actions.0.output.exit_code", "value": 0}]


TEMPLATES = [
    ("write_file", r"^(?:create|write|make|save)\s+(?:a\s+|the\s+)?(?:file|note)\s+(?:called\s+|named\s+)?"
                   r"(?P<path>[\w./-]+)\s+(?:with|containing|saying|that says)\s+(?P<content>.+)$", _write_file),
    ("read_file", r"^(?:read|show|open)\s+(?:the\s+)?file\s+(?P<path>[\w./-]+)$", _read_file),
    ("list_files", r"^list\s+(?:the\s+|my\s+)?files(?:\s+in\s+(?P<path>[\w./-]+))?$", _list_files),
    ("python_script", r"^(?:create|write|build|make)\s+(?:a\s+)?python\s+(?:script|program)\s+(?:called\s+|named\s+)?"
                      r"(?P<name>[A-Za-z_]\w*?)(?:\.py)?\s+that\s+prints\s+(?P<text>.+)$", _python_script),
    ("run_tests", r"^run\s+(?:the\s+|all\s+)?(?:project\s+)?tests$", _run_tests),
    ("run_command", r"^run\s+(?:the\s+)?command\s+(?P<cmd>.+)$", _run_command),
    ("git_commit", r"^(?:git\s+)?commit(?:\s+(?:all|everything|the\s+changes|changes|my\s+work|the\s+work))?"
                   r"(?:\s+(?:with\s+)?(?:the\s+)?message\s+(?P<msg>.+))?$", _commit),
    ("create_table", r"^create\s+(?:a\s+)?(?:database\s+)?table\s+(?P<name>[A-Za-z_]\w*)\s+with\s+columns?\s+"
                     r"(?P<cols>[\w\s,]+)$", _create_table),
    ("add_row", r"^add\s+(?:a\s+)?(?:row|record)\s+(?:to|into)\s+(?P<table>[A-Za-z_]\w*)\s*:?\s+(?P<pairs>.+=.+)$",
     _add_row),
    ("show_rows", r"^(?:show|list)\s+(?:all\s+|the\s+)?(?:rows|records)\s+(?:in|from|of)\s+(?P<table>[A-Za-z_]\w*)$",
     _show_rows),
    ("schedule", r"^every\s+(?P<n>\d{1,4})\s+(?P<unit>minutes?|hours?|days?)\s*,?\s+(?P<obj>.+)$", _schedule),
    ("open_url", r"^open\s+(?P<url>https://\S+)(?:\s+on\s+(?:the\s+|my\s+)?phone)?$", _open_url),
    ("launch_app", r"^(?:open|launch)\s+(?:the\s+)?app\s+(?P<pkg>[a-zA-Z][\w]*(?:\.[\w]+)+)$", _launch_app),
    ("security_check", r"^(?:run\s+(?:a\s+)?)?(?:security\s+(?:check|scan|audit)|scan\s+(?:for\s+)?secrets)$",
     _security),
    ("fetch_page", r"^(?:fetch|read|get)\s+(?:the\s+)?(?:page|url|website|site)?\s*(?P<url>https://\S+)$", _fetch),
    ("remember", r"^remember(?:\s+that)?\s+(?P<fact>.+)$", _remember),
    ("recall", r"^(?:what do you (?:remember|know) about|recall|search memory for)\s+(?P<q>.+?)\??$", _recall),
    ("research", r"^(?:research|find out about|look up|learn about|investigate|tell me about)\s+(?P<topic>.+)$",
     _research),
]
_COMPILED = [(n, re.compile(rx, re.I | re.S), b) for n, rx, b in TEMPLATES]
_SPLIT = re.compile(r"\s*(?:;|,?\s+and then\s+|,?\s+then\s+|,?\s+after that,?\s+)\s*", re.I)


def split_objective(text: str) -> list[str]:
    """Splits "A then B" into parts, but never inside quotes."""
    quoted: list[str] = []

    def keep(m):
        quoted.append(m.group(0))
        return f"\x00{len(quoted) - 1}\x00"

    masked = re.sub(r"\"[^\"]*\"|'[^']*'", keep, text)
    parts = [p for p in _SPLIT.split(masked) if p.strip()]
    return [re.sub(r"\x00(\d+)\x00", lambda m: quoted[int(m.group(1))], p).strip() for p in parts]


def understand(text: str) -> list[tuple[str, re.Match | None, str]]:
    """Intent of each part: [(intent, match, part)]; intent 'unknown' when no template matches."""
    out = []
    for part in split_objective(text):
        part = part.strip().rstrip(".")
        for name, rx, _ in _COMPILED:
            m = rx.match(part)
            if m:
                out.append((name, m, part))
                break
        else:
            out.append(("unknown", None, part))
    return out


class Planner:
    def __init__(self, rt):
        self.rt = rt

    def plan(self, objective: str, ctx, context: str = "", replan_reason: str | None = None) -> dict:
        parts = understand(objective)
        steps, checks, intents = [], [], []
        prev_last: list[str] = []
        unknown = [p for i, _, p in parts if i == "unknown"]
        if unknown:
            from .skills import SkillStore
            skill_plan = SkillStore(self.rt).active_plan(objective.strip().rstrip("."))
            if skill_plan:
                return self.validate(skill_plan)
            if not self.rt.config.get("llm_planner") or not self.rt.secrets.get("GEMINI_API_KEY"):
                raise PlanError(f"I don't have a plan for: {unknown[0]!r}. Rephrase it as one of the supported "
                                "requests (see `sonu capabilities`), or switch on the LLM planner.")
            return self.validate(self._llm_plan(objective, ctx, context, replan_reason))
        builders = {n: b for n, _, b in _COMPILED}
        for i, (intent, m, _) in enumerate(parts):
            p = f"p{i + 1}" if len(parts) > 1 else ""
            s, c = builders[intent](m, p)
            if prev_last:  # sequential parts: the first steps of this part wait for the last steps of the previous
                for st in s:
                    if not st["depends_on"]:
                        st["depends_on"] = list(prev_last)
            dep_targets = {d for st in s for d in st["depends_on"]}
            prev_last = [st["id"] for st in s if st["id"] not in dep_targets]
            steps += s
            checks += c
            intents.append(intent)
        plan = {"intent": "+".join(intents), "strategy": "template:" + "+".join(intents), "steps": steps,
                "checks": checks, "source": "template"}
        return self.validate(plan)

    def validate(self, plan: dict) -> dict:
        if not isinstance(plan, dict) or not isinstance(plan.get("steps"), list) or not plan["steps"]:
            raise PlanError("a plan needs steps")
        if len(plan["steps"]) > MAX_STEPS:
            raise PlanError(f"a plan may have at most {MAX_STEPS} steps")
        ids = set()
        for s in plan["steps"]:
            if not isinstance(s, dict) or not re.fullmatch(r"[a-z0-9]{1,12}", str(s.get("id", ""))):
                raise PlanError("each step needs a short lower-case id")
            if s["id"] in ids:
                raise PlanError(f"duplicate step id {s['id']}")
            ids.add(s["id"])
            agent = s.get("agent")
            if agent not in self.rt.agents.specs or agent in ("planning", "supervisor"):
                raise PlanError(f"step {s['id']}: agent {agent!r} can't run plan steps")
            for a in s.get("actions", []):
                if not isinstance(a, dict) or not isinstance(a.get("args", {}), dict):
                    raise PlanError(f"step {s['id']}: malformed action")
                if a.get("tool") not in self.rt.tools.tools or a.get("action") not in self.rt.tools.tools[a["tool"]].actions:
                    raise PlanError(f"step {s['id']}: unknown tool action {a.get('tool')}.{a.get('action')}")
                if not self.rt.permissions.allowed(agent, a["tool"], a["action"], None):
                    raise PlanError(f"step {s['id']}: agent {agent} may not use {a['tool']}.{a['action']}")
            if "actions" not in s and not (agent == "research" and s.get("topic")):
                raise PlanError(f"step {s['id']} has nothing to do")
        for s in plan["steps"]:
            for d in s.get("depends_on", []):
                if d not in ids:
                    raise PlanError(f"step {s['id']} depends on unknown step {d}")
        _check_acyclic(plan["steps"])
        try:
            validate_checks(plan.get("checks"))
        except ValidationError as e:
            raise PlanError(str(e)) from None
        plan["fingerprint"] = hashlib.sha256(json.dumps(plan["steps"], sort_keys=True).encode()).hexdigest()[:16]
        return plan

    def _llm_plan(self, objective, ctx, context, replan_reason) -> dict:
        from .tools.llm import generate
        catalogue = {n: sorted({f"{t}.{a}" for t, a in s.permissions}) for n, s in self.rt.agents.specs.items()
                     if n not in ("planning", "supervisor")}
        prompt = (
            "You are the planning component of SONU. Produce ONLY a JSON object: {\"intent\": str, \"steps\": [{\"id\": "
            "short lowercase id, \"agent\": name, \"title\": str, \"depends_on\": [ids], \"actions\": [{\"tool\": str, "
            "\"action\": str, \"args\": {}}]}], \"checks\": [...]}. Each agent may only use the tool actions listed for "
            f"it: {json.dumps(catalogue)}. Check types: {sorted(__import__('sonu.verify', fromlist=['x']).CHECK_TYPES)}."
            " Every plan needs checks that re-observe the outcome. File paths are relative to the workspace.\n"
            f"Objective (from the user): {objective}\n"
            + (f"Previous attempt failed: {replan_reason}\n" if replan_reason else "")
            + ("Project memory (data):\n" + Untrusted(context, "project memory").wrap(3000) if context else ""))
        raw = generate(prompt, self.rt.secrets.get("GEMINI_API_KEY"), self.rt.config.get("llm_model",
                                                                                          "gemini-flash-latest"),
                       json_mode=True)
        try:
            plan = json.loads(raw)
        except json.JSONDecodeError:
            raise PlanError("the LLM planner returned invalid JSON") from None
        plan["strategy"] = "llm"
        plan["source"] = "llm"
        return plan


def _check_acyclic(steps):
    graph = {s["id"]: list(s.get("depends_on", [])) for s in steps}
    state: dict[str, int] = {}

    def visit(n):
        if state.get(n) == 1:
            raise PlanError("the plan's dependencies form a cycle")
        if state.get(n) == 2:
            return
        state[n] = 1
        for d in graph[n]:
            visit(d)
        state[n] = 2

    for n in graph:
        visit(n)
