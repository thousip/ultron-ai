"""LEARN and controlled self-improvement.

- learn_from_task(): after every task, one strategy_outcomes row per step, a long-term "lesson" on success and a
  short-term "failure" note on failure (project memory).
- analyze(): finds RECURRING failures (same tool action + error class, >= threshold) from the execution logs.
- propose(): turns each finding into a versioned proposal in `skills` (status 'proposed'). Proposals may only
  change tuning values (timeouts, attempts, source counts) inside fixed bounds. They can NEVER touch permissions,
  secrets, authentication, the allowlists or code; anything else is rejected at creation.
- evaluate(): runs the regression test suite; a proposal becomes 'tested' only if the suite passes.
- activate(): only the user (CLI/API) may activate a tested proposal. Activation is audited and reversible
  (retire / activate an older version).
"""
from __future__ import annotations

import json
import subprocess
import sys
import time
from pathlib import Path

from . import db
from .security import PermissionDenied, ValidationError

# The only keys a self-improvement proposal may set, with their bounds.
TUNABLE = {"timeout_s": (10, 900), "max_attempts": (1, 5), "max_sources": (1, 5)}
FAILURE_THRESHOLD = 3


class Learning:
    def __init__(self, rt):
        self.rt = rt
        self.conn = rt.conn

    # ------------------------------------------------------------------ LEARN

    def learn_from_task(self, task_id: str) -> dict:
        task = self.conn.execute("SELECT * FROM tasks WHERE id=?", (task_id,)).fetchone()
        if task is None:
            raise ValidationError("unknown task")
        if self.conn.execute("SELECT 1 FROM memory_records WHERE project_id=? AND key=?",
                             (task["project_id"], f"outcome:{task_id}")).fetchone():
            return {"summary": "already recorded", "recorded": 0}  # idempotent on retry
        intents = [i["intent"] for i in json.loads(task["intent_json"] or "[]")]
        intent = "+".join(intents) or "unknown"
        strategy = f"template:{intent}"
        plan = self.conn.execute("SELECT result_json FROM subtasks WHERE task_id=? AND kind='plan' AND"
                                 " status='succeeded' ORDER BY seq DESC LIMIT 1", (task_id,)).fetchone()
        if plan:
            strategy = json.loads(plan["result_json"])["plan"].get("strategy", strategy)
        n = 0
        with db.tx(self.conn):
            for s in self.conn.execute("SELECT * FROM subtasks WHERE task_id=? AND kind='step' AND status IN"
                                       " ('succeeded','dead')", (task_id,)).fetchall():
                inp = json.loads(s["input_json"])
                tool = (inp.get("actions") or [{"tool": "browser"}])[0]["tool"]
                from .orchestrator import classify_error
                self.conn.execute(
                    "INSERT INTO strategy_outcomes(project_id, intent, strategy, agent, tool, outcome, error_class,"
                    " created_at) VALUES (?,?,?,?,?,?,?,?)",
                    (task["project_id"], intent, strategy, s["agent"], tool,
                     "success" if s["status"] == "succeeded" else "failure",
                     None if s["status"] == "succeeded" else classify_error(s["error"]), time.time()))
                n += 1
        mem = self.rt.memory
        if task["status"] == "succeeded":
            mem.remember(task["project_id"], f"lesson:{intent}", f"Objectives like '{task['objective'][:200]}' "
                         f"succeeded with strategy {strategy} and passed verification.", kind="long", source="memory",
                         tags="lesson success")
        else:
            mem.remember(task["project_id"], f"failure:{intent}", f"'{task['objective'][:200]}' ended "
                         f"{task['status']}: {(task['error'] or '')[:400]}", kind="short", source="memory",
                         tags="lesson failure")
        mem.remember(task["project_id"], f"outcome:{task_id}", f"{task['status']}: {task['objective'][:300]}",
                     kind="short", source="memory", task_id=None, tags="outcome")
        return {"summary": f"recorded {n} step outcome(s)", "recorded": n}

    # ------------------------------------------------------------------ SELF-IMPROVEMENT

    def analyze(self, threshold: int = FAILURE_THRESHOLD) -> list[dict]:
        from .orchestrator import classify_error
        groups: dict[tuple, dict] = {}
        for r in self.conn.execute("SELECT tool, action, status, error FROM tool_executions WHERE status IN"
                                   " ('error','timeout') ORDER BY id DESC LIMIT 2000"):
            cls = "timeout" if r["status"] == "timeout" else classify_error(r["error"])
            g = groups.setdefault((r["tool"], r["action"], cls), {"count": 0, "examples": []})
            g["count"] += 1
            if len(g["examples"]) < 3:
                g["examples"].append((r["error"] or "")[:160])
        total = {(r["tool"], r["action"]): r["c"] for r in self.conn.execute(
            "SELECT tool, action, COUNT(*) c FROM tool_executions GROUP BY tool, action")}
        out = []
        for (tool, action, cls), g in sorted(groups.items(), key=lambda kv: -kv[1]["count"]):
            if g["count"] >= threshold:
                out.append({"tool": tool, "action": action, "error_class": cls, "failures": g["count"],
                            "calls": total.get((tool, action), g["count"]), "examples": g["examples"]})
        strategies = [dict(r) for r in self.conn.execute(
            "SELECT intent, strategy, SUM(outcome='success') ok, SUM(outcome='failure') bad FROM strategy_outcomes"
            " GROUP BY intent, strategy HAVING bad >= ?", (threshold,))]
        for s in strategies:
            out.append({"strategy": s["strategy"], "intent": s["intent"], "failures": s["bad"], "successes": s["ok"]})
        return out

    def propose(self, findings: list[dict] | None = None) -> list[int]:
        findings = self.analyze() if findings is None else findings
        ids = []
        for f in findings:
            if "tool" not in f:
                continue  # strategy findings are reported for a human; no automatic change
            target = f"{f['tool']}.{f['action']}"
            current = self.tuning().get(target, {})
            if f["error_class"] in ("timeout", "network"):
                change = {"timeout_s": min(900, int(current.get("timeout_s", 180) * 1.5)),
                          "max_attempts": min(5, int(current.get("max_attempts", 3)) + 1)}
            elif f["error_class"] == "error":
                change = {"max_attempts": min(5, int(current.get("max_attempts", 3)) + 1)}
            else:
                continue  # denied/validation/unavailable failures are not fixed by tuning
            ids.append(self.create_proposal(f"tune_{f['tool']}_{f['action']}", target, change,
                                            f"{f['failures']} {f['error_class']} failures of {target} out of "
                                            f"{f['calls']} calls", source="self-improvement"))
        return ids

    def create_proposal(self, name: str, target: str, change: dict, reason: str, source: str) -> int:
        for k, v in change.items():
            if k not in TUNABLE:
                self.rt.audit.record(source, "skill.propose", name, "deny", None, {"key": k})
                raise PermissionDenied(f"self-improvement may not change '{k}' (only {sorted(TUNABLE)})")
            lo, hi = TUNABLE[k]
            if not isinstance(v, (int, float)) or not lo <= v <= hi:
                raise ValidationError(f"{k} must be between {lo} and {hi}")
        if target not in {f"{t}.{a}" for t, tool in self.rt.tools.tools.items() for a in tool.actions}:
            raise ValidationError(f"unknown tuning target {target}")
        with db.tx(self.conn):
            pending = self.conn.execute("SELECT id FROM skills WHERE name=? AND status IN ('proposed','tested')",
                                        (name,)).fetchone()
            if pending:
                return pending["id"]  # don't pile up duplicates of the same proposal
            v = (self.conn.execute("SELECT MAX(version) v FROM skills WHERE name=?", (name,)).fetchone()["v"] or 0) + 1
            cur = self.conn.execute(
                "INSERT INTO skills(name, version, description, definition_json, status, source, created_at)"
                " VALUES (?,?,?,?, 'proposed', ?, ?)",
                (name, v, reason, json.dumps({"kind": "tuning", "target": target, "change": change}), source,
                 time.time()))
        self.rt.audit.record(source, "skill.propose", f"{name}@{v}", "info", None, {"target": target, "change": change})
        return cur.lastrowid

    def evaluate(self, skill_id: int, test_cmd: list[str] | None = None) -> bool:
        """Runs the regression suite (core/tests) before a proposal can be activated."""
        row = self.conn.execute("SELECT * FROM skills WHERE id=?", (skill_id,)).fetchone()
        if not row or row["status"] not in ("proposed", "tested"):
            raise ValidationError("only proposed skills can be evaluated")
        if json.loads(row["definition_json"]).get("kind") == "plan":
            from .skills import SkillStore
            try:
                SkillStore(self.rt).check_plan(skill_id)
            except Exception as e:
                with db.tx(self.conn):
                    self.conn.execute("UPDATE skills SET status='rejected', test_report=? WHERE id=?",
                                      (f"plan check failed: {e}", skill_id))
                return False
        core = Path(__file__).resolve().parent.parent
        cmd = test_cmd or [sys.executable, "-m", "unittest", "discover", "-s", "tests", "-q"]
        env = {"PATH": "/usr/bin:/bin", "SONU_SKIP_SLOW": "1", "LANG": "C.UTF-8"}
        p = subprocess.run(cmd, cwd=core, capture_output=True, text=True, timeout=900, env=env)
        passed = p.returncode == 0
        report = (p.stderr or p.stdout)[-2000:]
        with db.tx(self.conn):
            self.conn.execute("UPDATE skills SET status=?, test_report=? WHERE id=?",
                              ("tested" if passed else "rejected", report, skill_id))
        self.rt.audit.record("system", "skill.evaluate", f"{row['name']}@{row['version']}", "info", None,
                             {"passed": passed})
        return passed

    def activate(self, skill_id: int, by: str) -> None:
        if by != "user":
            self.rt.audit.record(by, "skill.activate", str(skill_id), "deny", None, {"reason": "only the user"})
            raise PermissionDenied("only the user can activate a skill or improvement")
        with db.tx(self.conn):
            row = self.conn.execute("SELECT * FROM skills WHERE id=?", (skill_id,)).fetchone()
            if not row or row["status"] != "tested":
                raise ValidationError("only a tested skill can be activated (run evaluate first)")
            self.conn.execute("UPDATE skills SET status='retired' WHERE name=? AND status='active'", (row["name"],))
            self.conn.execute("UPDATE skills SET status='active', activated_at=? WHERE id=?", (time.time(), skill_id))
        self.rt.audit.record(by, "skill.activate", f"{row['name']}@{row['version']}", "allow", None,
                             json.loads(row["definition_json"]))

    def retire(self, skill_id: int, by: str) -> None:
        if by != "user":
            raise PermissionDenied("only the user can retire a skill")
        with db.tx(self.conn):
            self.conn.execute("UPDATE skills SET status='retired' WHERE id=? AND status='active'", (skill_id,))
        self.rt.audit.record(by, "skill.retire", str(skill_id), "info", None, {})

    def tuning(self) -> dict[str, dict]:
        """Active tuning values per tool action (applied when steps are queued)."""
        out: dict[str, dict] = {}
        for r in self.conn.execute("SELECT definition_json FROM skills WHERE status='active'"):
            d = json.loads(r["definition_json"])
            if d.get("kind") == "tuning":
                out.setdefault(d["target"], {}).update({k: v for k, v in d["change"].items() if k in TUNABLE})
        return out

    def skills(self) -> list[dict]:
        return [dict(r) for r in self.conn.execute(
            "SELECT id, name, version, status, source, description, definition_json FROM skills ORDER BY name, version")]
