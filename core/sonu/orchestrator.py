"""Central orchestrator: OBJECTIVE -> UNDERSTAND -> PLAN -> DELEGATE -> EXECUTE -> OBSERVE -> VERIFY -> LEARN -> COMPLETE.

The orchestrator holds no state in memory. `advance(task_id)` reads the task's subtasks from the database and does
the next thing; it is idempotent (every subtask it creates has a deterministic idempotency key), so it can be called
again after any crash, by any worker, as often as needed. The supervisor's decisions (reassign, re-plan, fail) are
made here and recorded as messages and audit events.
"""
from __future__ import annotations

import json
import time
import uuid

from . import db
from .planner import understand
from .security import ValidationError, check_text

MAX_REPLANS = 1
TERMINAL = ("succeeded", "failed", "cancelled")
NON_REASSIGNABLE = ("denied", "validation", "no_input")


class Orchestrator:
    def __init__(self, rt):
        self.rt = rt
        self.conn = rt.conn

    # ------------------------------------------------------------------ OBJECTIVE + UNDERSTAND

    def submit(self, project_id: str, objective: str, idempotency_key: str | None = None, source: str = "user") -> str:
        objective = check_text(objective, "objective", 4000)
        if not self.conn.execute("SELECT 1 FROM projects WHERE id=? AND status='active'", (project_id,)).fetchone():
            raise ValidationError("unknown or archived project")
        if idempotency_key:
            r = self.conn.execute("SELECT id FROM tasks WHERE idempotency_key=?", (idempotency_key,)).fetchone()
            if r:
                return r["id"]
        tid = uuid.uuid4().hex[:12]
        intents = [{"intent": i, "text": p} for i, _, p in understand(objective)]
        now = time.time()
        with db.tx(self.conn):
            self.conn.execute(
                "INSERT INTO tasks(id, project_id, objective, intent_json, status, idempotency_key, created_at, updated_at)"
                " VALUES (?,?,?,?,'planning',?,?,?)",
                (tid, project_id, objective, json.dumps(intents), idempotency_key, now, now))
            self.rt.queue.enqueue(task_id=tid, project_id=project_id, kind="plan", agent="planning",
                                  title="Plan the objective", input={"objective": objective, "step_id": "plan0",
                                                                     "plan_no": 0},
                                  idempotency_key=f"{tid}:plan:0", max_attempts=2, timeout_s=60, priority=3)
        self.rt.bus.send(project_id=project_id, task_id=tid, sender="orchestrator", recipient="*", kind="event",
                         topic="task.created", body={"task_id": tid, "objective": objective, "intents": intents})
        self.rt.audit.record(source, "task.submit", tid, "info", project_id, {"objective": objective[:200]})
        self.rt.metrics.inc("tasks_submitted_total")
        return tid

    # ------------------------------------------------------------------ the state machine

    def advance(self, task_id: str) -> str:
        task = self.conn.execute("SELECT * FROM tasks WHERE id=?", (task_id,)).fetchone()
        if task is None or task["status"] in TERMINAL:
            return task["status"] if task else "missing"
        subs = self.rt.queue.of_task(task_id)
        plan_no = max((s.input.get("plan_no", 0) for s in subs if s.kind == "plan"), default=0)
        plan_sub = _latest([s for s in subs if s.kind == "plan" and s.input.get("plan_no") == plan_no])
        if plan_sub is None:
            return task["status"]
        if plan_sub.status == "dead":
            return self._finish(task, "failed", error=f"planning failed: {plan_sub.error}")
        if plan_sub.status != "succeeded":
            return task["status"]
        plan = plan_sub.result["plan"]
        steps = self._materialize(task, plan, plan_no)
        if task["status"] == "planning":
            self._set_status(task_id, "running")
        effective = {sid: _latest([s for s in subs if s.kind == "step" and s.input.get("plan_no") == plan_no
                                   and s.input.get("step_id") == sid]) for sid in steps}
        if any(s is None for s in effective.values()):
            return "running"  # just materialized; reload next time
        for sid, s in effective.items():
            if s.status == "dead":
                return self._handle_dead(task, s, plan_no)
        if not all(s.status == "succeeded" for s in effective.values()):
            return "running"
        # VERIFY: independent re-observation by the testing agent
        verify_key = f"{task_id}:verify:{plan_no}"
        vid, created = self.rt.queue.enqueue(
            task_id=task_id, project_id=task["project_id"], kind="verify", agent="testing",
            title="Verify the outcome", input={"checks": plan["checks"], "step_id": f"verify{plan_no}",
                                               "plan_no": plan_no}, idempotency_key=verify_key, max_attempts=2,
            timeout_s=300, priority=2)
        if created:
            self._set_status(task_id, "verifying")
            return "verifying"
        v = self.rt.queue.get(vid)
        if v.status == "dead":
            return self._finish(task, "failed", error=f"verification could not run: {v.error}")
        if v.status != "succeeded":
            return "verifying"
        if v.result["passed"]:
            return self._finish(task, "succeeded", result=self._summary(plan, effective, v.result))
        failed = [c for c in v.result["checks"] if not c["passed"]]
        reason = "; ".join(f"{c['check']['type']}: {c['detail']}" for c in failed)[:800]
        return self._replan_or_fail(task, f"verification failed: {reason}", plan_no)

    def _materialize(self, task, plan: dict, plan_no: int) -> list[str]:
        """DELEGATE: one queued subtask per plan step, dependencies mapped to subtask ids. Idempotent."""
        ids: dict[str, str] = {}
        order = _topological(plan["steps"])
        tuning = self.rt.learning.tuning()
        for s in order:
            key = f"{task['id']}:{plan_no}:step:{s['id']}"
            inp = {k: v for k, v in s.items() if k not in ("id", "agent", "title", "depends_on")}
            inp.update({"step_id": s["id"], "plan_no": plan_no})
            first = (s.get("actions") or [{"tool": "browser", "action": "search"}])[0]
            tune = tuning.get(f"{first['tool']}.{first['action']}", {})
            sid, created = self.rt.queue.enqueue(
                task_id=task["id"], project_id=task["project_id"], kind="step", agent=s["agent"],
                title=s.get("title", s["id"]), input=inp, idempotency_key=key,
                depends_on=[ids[d] for d in s.get("depends_on", [])],
                max_attempts=int(tune.get("max_attempts", 3)), timeout_s=float(tune.get("timeout_s", 180)))
            ids[s["id"]] = sid
            if created:
                self.rt.bus.send(project_id=task["project_id"], task_id=task["id"], sender="orchestrator",
                                 recipient=s["agent"], kind="request", topic="subtask.assign",
                                 body={"subtask_id": sid, "title": s.get("title", s["id"])})
        if order and not self.conn.execute("SELECT 1 FROM messages WHERE task_id=? AND topic='task.planned' AND"
                                           " json_extract(body_json, '$.plan_no')=?", (task["id"], plan_no)).fetchone():
            self.rt.bus.send(project_id=task["project_id"], task_id=task["id"], sender="orchestrator", recipient="*",
                             kind="event", topic="task.planned",
                             body={"task_id": task["id"], "plan_no": plan_no, "intent": plan["intent"],
                                   "steps": [{"id": s["id"], "agent": s["agent"], "title": s.get("title")}
                                             for s in order]})
        return list(ids)

    # ------------------------------------------------------------------ SUPERVISOR decisions

    def _handle_dead(self, task, sub, plan_no: int) -> str:
        err_class = classify_error(sub.error)
        tried = {s.agent for s in self.rt.queue.of_task(task["id"]) if s.input.get("step_id") == sub.input["step_id"]
                 and s.input.get("plan_no") == plan_no}
        if err_class not in NON_REASSIGNABLE:
            alt = self._alternative(sub, tried)
            if alt:
                return self._reassign(task, sub, alt, plan_no, len(tried))
        if err_class == "denied":
            # A security refusal is final: re-planning around it would be an attempt to get past the rule.
            return self._finish(task, "failed", error=f"step '{sub.title}' was refused: {sub.error}")
        return self._replan_or_fail(task, f"step '{sub.title}' failed after {sub.attempts} attempt(s): {sub.error}",
                                    plan_no)

    def _alternative(self, sub, tried: set[str]) -> str | None:
        actions = sub.input.get("actions")
        if not actions:
            same_cls = type(self.rt.agents.get(sub.agent))
            cands = [n for n in self.rt.agents.specs if n not in tried and type(self.rt.agents.get(n)) is same_cls
                     and n not in ("planning", "supervisor")]
            return cands[0] if cands else None
        needs = sorted({(a["tool"], a["action"]) for a in actions})
        cands = [n for n in self.rt.agents.capable(needs, exclude=tried | {"planning", "supervisor"})]
        return cands[0] if cands else None

    def _reassign(self, task, sub, agent: str, plan_no: int, n: int) -> str:
        key = f"{task['id']}:{plan_no}:step:{sub.input['step_id']}:reassign:{n}"
        with db.tx(self.conn):
            new_id, created = self.rt.queue.enqueue(
                task_id=task["id"], project_id=task["project_id"], kind="step", agent=agent, title=sub.title,
                input=sub.input, idempotency_key=key, max_attempts=sub.max_attempts, timeout_s=sub.timeout_s)
            # Dependents that waited for the dead subtask now wait for its replacement.
            self.conn.execute("UPDATE subtask_deps SET depends_on=? WHERE depends_on=? AND subtask_id IN"
                              " (SELECT id FROM subtasks WHERE status='blocked')", (new_id, sub.id))
        if created:
            self.rt.bus.send(project_id=task["project_id"], task_id=task["id"], sender="supervisor", recipient=agent,
                             kind="event", topic="subtask.reassigned",
                             body={"subtask_id": new_id, "from_agent": sub.agent, "to_agent": agent,
                                   "reason": (sub.error or "")[:300]})
            self.rt.audit.record("supervisor", "subtask.reassign", new_id, "info", task["project_id"],
                                 {"from": sub.agent, "to": agent})
            self.rt.metrics.inc("reassignments_total")
        return "running"

    def _replan_or_fail(self, task, reason: str, plan_no: int) -> str:
        if task["replans"] >= MAX_REPLANS:
            return self._finish(task, "failed", error=reason)
        nxt = plan_no + 1
        with db.tx(self.conn):
            n = self.conn.execute("UPDATE tasks SET replans=replans+1, status='planning', updated_at=? WHERE id=? AND"
                                  " replans=?", (time.time(), task["id"], task["replans"])).rowcount
            if n == 0:
                return "planning"  # another worker already re-planned
            self.conn.execute("UPDATE subtasks SET status='cancelled', finished_at=? WHERE task_id=? AND status IN"
                              " ('blocked','queued')", (time.time(), task["id"]))
            self.conn.execute("INSERT INTO recovery_events(ts, kind, subtask_id, detail) VALUES (?, 'replanned', NULL, ?)",
                              (time.time(), f"task {task['id']}: {reason[:500]}"))
            self.rt.queue.enqueue(task_id=task["id"], project_id=task["project_id"], kind="plan", agent="planning",
                                  title="Re-plan after a failure",
                                  input={"objective": task["objective"], "step_id": f"plan{nxt}", "plan_no": nxt,
                                         "replan_reason": reason}, idempotency_key=f"{task['id']}:plan:{nxt}",
                                  max_attempts=2, timeout_s=60, priority=3)
        self.rt.audit.record("supervisor", "task.replan", task["id"], "info", task["project_id"], {"reason": reason})
        return "planning"

    # ------------------------------------------------------------------ COMPLETE + LEARN

    def _finish(self, task, status: str, result: dict | None = None, error: str | None = None) -> str:
        now = time.time()
        with db.tx(self.conn):
            n = self.conn.execute(
                "UPDATE tasks SET status=?, result_json=?, error=?, finished_at=?, updated_at=? WHERE id=? AND status"
                " NOT IN ('succeeded','failed','cancelled')",
                (status, json.dumps(result) if result else None, error, now, now, task["id"])).rowcount
            if n:
                self.conn.execute("UPDATE subtasks SET status='cancelled', finished_at=? WHERE task_id=? AND status IN"
                                  " ('blocked','queued')", (now, task["id"]))
        if not n:
            return self.conn.execute("SELECT status FROM tasks WHERE id=?", (task["id"],)).fetchone()["status"]
        self.rt.memory.end_task(task["project_id"], task["id"])
        self.rt.queue.enqueue(task_id=task["id"], project_id=task["project_id"], kind="learn", agent="memory",
                              title="Record what was learned", input={"task_id": task["id"], "step_id": "learn"},
                              idempotency_key=f"{task['id']}:learn", max_attempts=3, timeout_s=60, priority=8)
        self.rt.bus.send(project_id=task["project_id"], task_id=task["id"], sender="orchestrator", recipient="*",
                         kind="event", topic="task.finished", body={"task_id": task["id"], "status": status,
                                                                    "error": error})
        self.rt.audit.record("orchestrator", "task.finish", task["id"], "info", task["project_id"],
                             {"status": status, "error": (error or "")[:300]})
        self.rt.metrics.inc("tasks_finished_total", status=status)
        self.rt.logger.info("task.finished", task=task["id"], status=status, error=error)
        return status

    def _summary(self, plan, effective, verification) -> dict:
        steps = []
        for sid, s in effective.items():
            r = s.result or {}
            steps.append({"step": sid, "agent": s.agent, "title": s.title, "summary": r.get("summary"),
                          "untrusted": bool(r.get("untrusted"))})
        return {"intent": plan["intent"], "strategy": plan["strategy"], "steps": steps,
                "verification": {"level": verification["level"], "checks": [
                    {"type": c["check"]["type"], "passed": c["passed"], "detail": c["detail"]}
                    for c in verification["checks"]]}}

    def _set_status(self, task_id: str, status: str) -> None:
        with db.tx(self.conn):
            self.conn.execute("UPDATE tasks SET status=?, updated_at=? WHERE id=? AND status NOT IN"
                              " ('succeeded','failed','cancelled')", (status, time.time(), task_id))

    def cancel(self, task_id: str, by: str = "user") -> bool:
        task = self.conn.execute("SELECT * FROM tasks WHERE id=?", (task_id,)).fetchone()
        if not task or task["status"] in TERMINAL:
            return False
        self.rt.queue.cancel_task(task_id)
        self._finish(task, "cancelled", error=f"cancelled by {by}")
        return True

    def active_tasks(self) -> list[str]:
        return [r["id"] for r in self.conn.execute("SELECT id FROM tasks WHERE status IN ('planning','running','verifying')")]

    def task(self, task_id: str) -> dict | None:
        r = self.conn.execute("SELECT * FROM tasks WHERE id=?", (task_id,)).fetchone()
        if not r:
            return None
        d = dict(r)
        d["result"] = json.loads(d.pop("result_json")) if d["result_json"] else None
        d["intents"] = json.loads(d.pop("intent_json") or "[]")
        d["subtasks"] = [{"id": s.id, "seq": s.seq, "kind": s.kind, "agent": s.agent, "title": s.title,
                          "status": s.status, "attempts": s.attempts, "error": s.error}
                         for s in self.rt.queue.of_task(task_id)]
        return d


def classify_error(error: str | None) -> str:
    e = (error or "").lower()
    if "(denied)" in e or "permission" in e or "not allowed" in e or "refused" in e or "allowlist" in e:
        return "denied"
    if "isn't available" in e or "has no '" in e:
        return "no_input"
    if "timed out" in e or "timeout" in e or "lease expired" in e:
        return "timeout"
    if "(unavailable)" in e or "not available" in e:
        return "unavailable"
    if "network" in e or "http " in e:
        return "network"
    if "missing argument" in e or "invalid" in e or "must be" in e:
        return "validation"
    return "error"


def _latest(subs):
    return max(subs, key=lambda s: s.seq) if subs else None


def _topological(steps: list[dict]) -> list[dict]:
    by_id = {s["id"]: s for s in steps}
    out, seen = [], set()

    def visit(s):
        if s["id"] in seen:
            return
        for d in s.get("depends_on", []):
            visit(by_id[d])
        seen.add(s["id"])
        out.append(s)

    for s in steps:
        visit(s)
    return out
