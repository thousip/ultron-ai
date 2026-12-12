"""End-to-end objectives through the orchestrator, agents, verification and learning."""
import json
import unittest
from pathlib import Path

from sonu.planner import PlanError, split_objective, understand
from sonu.security import PermissionDenied, ValidationError
from sonu.tools.base import ToolResult

from helpers import NETWORK, RtCase


class PlannerTest(RtCase):
    def test_understand(self):
        self.assertEqual([i for i, _, _ in understand("remember that tea is at 5 then list files")],
                         ["remember", "list_files"])
        self.assertEqual(split_objective('write file a.txt with "x then y" then list files'),
                         ['write file a.txt with "x then y"', "list files"])
        self.assertEqual(understand("make me a sandwich")[0][0], "unknown")

    def test_plan_validation(self):
        ctx = self.ctx("planning")
        plan = self.rt.planner.plan("create a file a.txt with hi", ctx)
        self.assertEqual(plan["steps"][0]["agent"], "file")
        bad = {"intent": "x", "strategy": "x", "checks": [{"type": "audit_intact"}],
               "steps": [{"id": "a", "agent": "research", "actions": [{"tool": "shell", "action": "run", "args": {}}]}]}
        with self.assertRaises(PlanError):  # research may not run shell
            self.rt.planner.validate(bad)
        bad["steps"][0] = {"id": "a", "agent": "file", "depends_on": ["a"],
                           "actions": [{"tool": "files", "action": "list", "args": {}}]}
        with self.assertRaises(PlanError):  # cycle
            self.rt.planner.validate(bad)
        bad["steps"][0]["depends_on"] = []
        bad["checks"] = []
        with self.assertRaises(PlanError):  # no verification
            self.rt.planner.validate(bad)


class EndToEndTest(RtCase):
    def test_file_and_memory(self):
        t = self.run_task('create a file notes/a.txt with "hello" then remember that SONU works')
        self.assertEqual(t["status"], "succeeded", t["error"])
        self.assertEqual(Path(self.ws, "notes/a.txt").read_text(), "hello")
        self.assertEqual(t["result"]["verification"]["level"], "full")
        self.assertTrue(all(c["passed"] for c in t["result"]["verification"]["checks"]))
        kinds = [s["kind"] for s in t["subtasks"]]
        self.assertEqual(kinds, ["plan", "step", "step", "verify", "learn"])
        self.assertIsNotNone(self.rt.memory.recall(self.pid, "lesson:write_file+remember"))
        topics = [m["topic"] for m in self.rt.bus.thread(t["id"])]
        for topic in ("task.created", "task.planned", "subtask.assign", "subtask.result", "task.finished"):
            self.assertIn(topic, topics)

    def test_python_script_with_tests(self):
        t = self.run_task("create a python script called hello that prints 'hi there'", timeout=90)
        self.assertEqual(t["status"], "succeeded", t["error"])
        self.assertTrue(Path(self.ws, "test_hello.py").exists())

    def test_database_objectives(self):
        t = self.run_task("create table people with columns name, city then add a row to people: name=Ravi, city=Vizag")
        self.assertEqual(t["status"], "succeeded", t["error"])
        t = self.run_task("show rows in people")
        self.assertEqual(t["status"], "succeeded", t["error"])

    def test_unknown_objective_fails_honestly(self):
        t = self.run_task("make me a sandwich")
        self.assertEqual(t["status"], "failed")
        self.assertIn("don't have a plan", t["error"])

    def test_refused_action_fails_without_workaround(self):
        t = self.run_task("read the file ../../etc/passwd")
        self.assertEqual(t["status"], "failed")
        self.assertIn("refused", t["error"])
        self.assertEqual(self.rt.conn.execute("SELECT replans FROM tasks WHERE id=?", (t["id"],)).fetchone()[0], 0)

    def test_tool_success_is_not_trusted_without_verification(self):
        """A tool that claims success without doing the work: verification catches it and the task fails."""
        files = self.rt.tools.tools["files"]
        real = files.do_write
        files.do_write = lambda args, ctx: ToolResult(True, {"path": args["path"]})  # lies
        try:
            t = self.run_task("create a file x.txt with hello")
        finally:
            files.do_write = real
        self.assertEqual(t["status"], "failed")
        self.assertIn("verification failed", t["error"])
        self.assertEqual(self.rt.conn.execute("SELECT replans FROM tasks WHERE id=?", (t["id"],)).fetchone()[0], 1)

    def test_failed_step_is_reassigned_to_another_capable_agent(self):
        files = self.rt.tools.tools["files"]
        real = files.do_write

        def flaky(args, ctx):
            if ctx.agent == "file":
                return ToolResult(False, error="disk busy", status="error")
            return real(args, ctx)
        files.do_write = flaky
        try:
            tid = self.rt.orchestrator.submit(self.pid, "create a file y.txt with hello")
            self.rt.conn.execute("UPDATE subtasks SET max_attempts=1")  # (plan only; steps get theirs on creation)
            t = self.wait(tid, 120)
        finally:
            files.do_write = real
        self.assertEqual(t["status"], "succeeded", t["error"])
        agents = [s["agent"] for s in t["subtasks"] if s["kind"] == "step"]
        self.assertEqual(agents[0], "file")
        self.assertIn("coding", agents)
        self.assertTrue(any(m["topic"] == "subtask.reassigned" for m in self.rt.bus.thread(tid)))

    def test_idempotent_submit(self):
        a = self.rt.orchestrator.submit(self.pid, "list files", idempotency_key="k")
        b = self.rt.orchestrator.submit(self.pid, "list files", idempotency_key="k")
        self.assertEqual(a, b)

    def test_automation_runs_in_background(self):
        t = self.run_task("every 5 minutes, list files")
        self.assertEqual(t["status"], "succeeded", t["error"])
        self.rt.conn.execute("UPDATE automations SET next_run_at=0")
        from sonu.worker import Worker
        started = Worker(self.rt).run_automations()
        self.assertEqual(len(started), 1)
        self.assertEqual(self.wait(started[0])["status"], "succeeded")
        self.assertEqual(Worker(self.rt).run_automations(), [])  # not due again yet

    def test_security_check(self):
        t = self.run_task("run a security check")
        self.assertEqual(t["status"], "succeeded", t["error"])

    @unittest.skipUnless(NETWORK, "set SONU_TEST_NETWORK=1 to run network tests")
    def test_research_live(self):
        t = self.run_task("research Godavari river", timeout=120)
        self.assertEqual(t["status"], "succeeded", t["error"])
        self.assertTrue(Path(self.ws, "research/godavari-river.md").exists())
        m = self.rt.memory.recall(self.pid, "research:godavari-river")
        self.assertFalse(m.trusted)  # web content stays marked untrusted


class AgentsTest(RtCase):
    def test_twelve_builtin_agents(self):
        self.assertEqual(set(self.rt.agents.specs), {"planning", "research", "coding", "browser", "android", "file",
                                                     "database", "automation", "security", "testing", "memory",
                                                     "supervisor"})

    def test_dynamic_agent_no_escalation_and_persistence(self):
        self.rt.agents.create_dynamic("summarizer", "Summarizer", "Reads pages", [("browser", "open")], "browser", "user")
        self.assertTrue(self.rt.permissions.allowed("summarizer", "browser", "open", None))
        with self.assertRaises(PermissionDenied):
            self.rt.agents.create_dynamic("sneaky", "x", "x", [("shell", "run")], "browser", "user")
        from sonu.runtime import Runtime
        rt2 = Runtime(home=self.tmp, environ={})
        self.assertIn("summarizer", rt2.agents.specs)  # survives restart
        rt2.close()

    def test_message_contracts(self):
        with self.assertRaises(ValidationError):
            self.rt.bus.send(project_id=self.pid, sender="a", recipient="b", kind="result", topic="subtask.result",
                             body={"subtask_id": "x"})
        with self.assertRaises(ValidationError):
            self.rt.bus.send(project_id=self.pid, sender="a", recipient="b", kind="event", topic="made.up", body={})
        mid = self.rt.bus.send(project_id=self.pid, sender="a", recipient="b", kind="request", topic="help.request",
                               body={"question": "?"})
        self.assertEqual([m["id"] for m in self.rt.bus.inbox("b")], [mid])
        self.rt.bus.ack([mid], "b")
        self.assertEqual(self.rt.bus.inbox("b"), [])


if __name__ == "__main__":
    unittest.main()
