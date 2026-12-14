"""Crash recovery with a real killed process, the HTTP API, skills and controlled self-improvement."""
import json
import os
import signal
import subprocess
import sys
import threading
import time
import unittest
import urllib.error
import urllib.request
from pathlib import Path

from sonu.security import PermissionDenied
from sonu.skills import SkillStore

from helpers import RtCase

CORE = str(Path(__file__).resolve().parent.parent)

SLOW_SKILL = {
    "name": "slow_job", "description": "test: three actions, the middle one slow", "trigger": "^slow job$",
    "example": "slow job",
    "steps": [{"id": "a", "agent": "coding", "title": "slow", "depends_on": [], "actions": [
        {"tool": "files", "action": "write", "args": {"path": "first.txt", "content": "1", "overwrite": True}},
        {"tool": "shell", "action": "run", "args": {"argv": ["python3", "-c", "import time; time.sleep(6)"]}},
        {"tool": "files", "action": "write", "args": {"path": "second.txt", "content": "2", "overwrite": True}}]}],
    "checks": [{"type": "file_exists", "path": "first.txt"}, {"type": "file_contains", "path": "second.txt", "text": "2"}],
}


def activate_skill(rt, defn):
    sid = SkillStore(rt).install(defn)
    assert rt.learning.evaluate(sid, test_cmd=[sys.executable, "-c", "pass"])
    rt.learning.activate(sid, "user")
    return sid


class CrashRecoveryTest(RtCase):
    @unittest.skipIf(os.environ.get("SONU_SKIP_SLOW") == "1", "slow")
    def test_killed_worker_resumes_from_checkpoint(self):
        activate_skill(self.rt, SLOW_SKILL)
        tid = self.rt.orchestrator.submit(self.pid, "slow job")
        child = subprocess.Popen(
            [sys.executable, "-c", "import sys; from sonu.runtime import Runtime; from sonu.worker import Worker;"
             f"Worker(Runtime(home={self.tmp!r}, environ={{}}), worker_id='crashy', lease_s=2, poll_s=0.05).run()"],
            cwd=CORE, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            deadline = time.time() + 60
            while time.time() < deadline:  # wait until the step saved its first checkpoint and started sleeping
                n = self.rt.conn.execute("SELECT COUNT(*) FROM checkpoints").fetchone()[0]
                if n >= 1:
                    break
                time.sleep(0.1)
            self.assertGreaterEqual(n, 1, "child never reached the checkpoint")
            time.sleep(1)
            child.send_signal(signal.SIGKILL)  # crash: no clean-up at all
            child.wait(10)
        finally:
            if child.poll() is None:
                child.kill()
        self.assertFalse(Path(self.ws, "second.txt").exists())
        t = self.wait(tid, 90)
        self.assertEqual(t["status"], "succeeded", t["error"])
        writes = self.rt.conn.execute("SELECT COUNT(*) FROM tool_executions WHERE tool='files' AND action='write' AND"
                                      " args_json LIKE '%first.txt%'").fetchone()[0]
        self.assertEqual(writes, 1, "the action finished before the crash was repeated")
        kinds = {r[0] for r in self.rt.conn.execute("SELECT kind FROM recovery_events")}
        self.assertIn("resumed_from_checkpoint", kinds)
        self.assertTrue(kinds & {"lease_expired", "requeued"})

    def test_timeout_dead_letter_then_replan(self):
        defn = dict(SLOW_SKILL, name="sleepy", trigger="^sleepy$", example="sleepy")
        activate_skill(self.rt, defn)
        tid = self.rt.orchestrator.submit(self.pid, "sleepy")
        from sonu.worker import Worker
        w = Worker(self.rt, lease_s=5, poll_s=0.02)
        w.run(max_subtasks=1)  # plan
        self.rt.conn.execute("UPDATE subtasks SET timeout_s=1, max_attempts=1 WHERE kind='step'")
        t = self.wait(tid, 60)
        # The timed-out step is dead-lettered; no other agent can run it, so the supervisor re-plans once and the
        # fresh plan (normal limits) succeeds.
        self.assertEqual(t["status"], "succeeded", t["error"])
        self.assertEqual(self.rt.conn.execute("SELECT replans FROM tasks WHERE id=?", (tid,)).fetchone()[0], 1)
        kinds = {r[0] for r in self.rt.conn.execute("SELECT kind FROM recovery_events")}
        self.assertTrue({"timeout", "dead_lettered"} <= kinds)


class ApiTest(RtCase):
    TOKEN = "t" * 32

    def setUp(self):
        super().setUp()
        from sonu.api import make_server
        self.srv = make_server(self.tmp, self.TOKEN, port=0)
        threading.Thread(target=self.srv.serve_forever, daemon=True).start()
        self.base = f"http://127.0.0.1:{self.srv.server_address[1]}"

    def tearDown(self):
        self.srv.shutdown()
        self.srv.rt.close()
        super().tearDown()

    def req(self, method, path, body=None, token=TOKEN):
        r = urllib.request.Request(self.base + path, method=method, data=json.dumps(body).encode() if body else None,
                                   headers={"Authorization": f"Bearer {token}", "Content-Type": "application/json"})
        try:
            with urllib.request.urlopen(r, timeout=10) as resp:
                return resp.status, json.loads(resp.read() or b"null")
        except urllib.error.HTTPError as e:
            return e.code, json.loads(e.read() or b"null")

    def test_auth_and_objective_flow(self):
        self.assertEqual(self.req("GET", "/v1/health", token="x")[0], 200)
        self.assertEqual(self.req("GET", "/v1/projects", token="wrong")[0], 401)
        code, body = self.req("POST", "/v1/objectives", {"project": "test", "objective": "list files"})
        self.assertEqual(code, 202)
        t = self.wait(body["task_id"])
        self.assertEqual(t["status"], "succeeded")
        code, body = self.req("GET", f"/v1/tasks/{t['id']}")
        self.assertEqual((code, body["status"]), (200, "succeeded"))
        self.assertEqual(self.req("POST", "/v1/objectives", {"project": "nope", "objective": "x"})[0], 400)

    def test_short_token_refused(self):
        from sonu.api import make_server
        from sonu.security import SecurityError
        with self.assertRaises(SecurityError):
            make_server(self.tmp, "short", port=0)


class ServeProcessTest(RtCase):
    def test_sigterm_stops_server_and_worker(self):
        """`sonu serve --with-worker` must exit on SIGTERM (Termux/systemd stop); it used to keep serving."""
        import socket
        with socket.socket() as sk:
            sk.bind(("127.0.0.1", 0))
            port = sk.getsockname()[1]
        env = dict(os.environ, SONU_API_TOKEN="s" * 32)
        child = subprocess.Popen([sys.executable, "-m", "sonu", "--home", self.tmp, "serve", "--with-worker", "--port", str(port)],
                                 cwd=CORE, env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            deadline = time.time() + 30
            while time.time() < deadline:
                try:
                    with urllib.request.urlopen(f"http://127.0.0.1:{port}/v1/health", timeout=2) as r:
                        if r.status == 200:
                            break
                except OSError:
                    time.sleep(0.2)
            else:
                self.fail("server never answered")
            child.send_signal(signal.SIGTERM)
            self.assertEqual(child.wait(15), 0)
        finally:
            if child.poll() is None:
                child.kill()
                child.wait(5)


class SelfImprovementTest(RtCase):
    def _fail_shell(self, n):
        ctx = self.ctx("coding")
        for _ in range(n):
            self.rt.tools.invoke("shell", "run", {"argv": ["python3", "-c", "raise SystemExit(1)"]}, ctx)

    def test_analyze_propose_evaluate_activate(self):
        self._fail_shell(3)
        findings = self.rt.learning.analyze()
        self.assertTrue(any(f.get("tool") == "shell" and f["failures"] >= 3 for f in findings))
        ids = self.rt.learning.propose()
        self.assertEqual(len(ids), 1)
        self.assertEqual(self.rt.learning.propose(), ids)  # no duplicate proposals
        with self.assertRaises(PermissionDenied):
            self.rt.learning.activate(ids[0], by="supervisor")  # agents never activate changes
        with self.assertRaises(Exception):
            self.rt.learning.activate(ids[0], by="user")  # not tested yet
        self.assertFalse(self.rt.learning.evaluate(ids[0], test_cmd=[sys.executable, "-c", "raise SystemExit(1)"]))
        ids = self.rt.learning.propose()
        self.assertTrue(self.rt.learning.evaluate(ids[0], test_cmd=[sys.executable, "-c", "pass"]))
        self.rt.learning.activate(ids[0], by="user")
        self.assertEqual(self.rt.learning.tuning()["shell.run"]["max_attempts"], 4)
        t = self.run_task("run the command echo tuned", timeout=60)
        self.assertEqual(t["status"], "succeeded", t["error"])
        step = self.rt.conn.execute("SELECT max_attempts FROM subtasks WHERE task_id=? AND kind='step'",
                                    (t["id"],)).fetchone()
        self.assertEqual(step[0], 4)  # the activated improvement is in effect

    def test_proposals_cannot_touch_security(self):
        with self.assertRaises(PermissionDenied):
            self.rt.learning.create_proposal("evil", "shell.run", {"permissions": ["*"]}, "x", "self-improvement")
        with self.assertRaises(Exception):
            self.rt.learning.create_proposal("big", "shell.run", {"max_attempts": 50}, "x", "self-improvement")
        with self.assertRaises(PermissionDenied):
            SkillStore(self.rt).install(dict(SLOW_SKILL, name="bad", description="grant shell_allow"))

    def test_installed_skill(self):
        sid = SkillStore(self.rt).install(str(Path(CORE, "skills/daily_note.json")))
        t = self.run_task("daily note: bought milk")
        self.assertEqual(t["status"], "failed")  # not active yet
        self.assertTrue(self.rt.learning.evaluate(sid, test_cmd=[sys.executable, "-c", "pass"]))
        self.rt.learning.activate(sid, "user")
        t = self.run_task("daily note: bought milk")
        self.assertEqual(t["status"], "succeeded", t["error"])
        self.assertEqual(Path(self.ws, "notes/daily/bought-milk.md").read_text(), "bought milk\n")


if __name__ == "__main__":
    unittest.main()
