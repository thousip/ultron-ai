"""Tool adapters and the checked tool path (permissions, sandbox, records)."""
import os
import shutil
import unittest
from pathlib import Path

from helpers import NETWORK, RtCase


class ToolTest(RtCase):
    def call(self, agent, tool, action, **args):
        return self.rt.tools.invoke(tool, action, args, self.ctx(agent))

    def test_files_write_read_backup(self):
        r = self.call("file", "files", "write", path="a/b.txt", content="hello")
        self.assertTrue(r.ok, r.error)
        self.assertEqual(Path(self.ws, "a/b.txt").read_text(), "hello")
        self.assertFalse(self.call("file", "files", "write", path="a/b.txt", content="x").ok)  # no silent overwrite
        r = self.call("file", "files", "write", path="a/b.txt", content="new", overwrite=True)
        self.assertTrue(r.ok)
        self.assertEqual(Path(self.ws, r.output["backup"]).read_text(), "hello")  # old version kept
        self.assertEqual(self.call("file", "files", "read", path="a/b.txt").output, "new")
        self.assertEqual(self.call("file", "files", "write", path="../out.txt", content="x").status, "denied")
        self.assertNotIn("delete", self.rt.tools.tools["files"].actions)

    def test_permission_is_enforced_and_recorded(self):
        r = self.call("research", "files", "write", path="x.txt", content="x")
        self.assertEqual(r.status, "denied")
        self.assertFalse(Path(self.ws, "x.txt").exists())
        row = self.rt.conn.execute("SELECT status FROM tool_executions ORDER BY id DESC LIMIT 1").fetchone()
        self.assertEqual(row[0], "denied")
        self.assertEqual(self.call("file", "shell", "run", argv=["echo", "x"]).status, "denied")

    def test_shell_controls(self):
        r = self.call("coding", "shell", "run", argv=["echo", "hi"])
        self.assertTrue(r.ok)
        self.assertEqual(r.output["stdout"].strip(), "hi")
        self.assertEqual(self.call("coding", "shell", "run", argv=["rm", "x"]).status, "denied")
        self.assertEqual(self.call("coding", "shell", "run", argv=["/bin/echo", "x"]).status, "denied")
        self.assertEqual(self.call("coding", "shell", "run", argv=["cat", "/etc/passwd"]).status, "denied")
        self.assertEqual(self.call("coding", "shell", "run", argv=["cat", "../x"]).status, "denied")
        # Secrets in the environment are not inherited by programs.
        os.environ["SONU_TEST_SECRET"] = "should-not-leak"
        try:
            r = self.call("coding", "shell", "run", argv=["python3", "-c", "import os;print(os.environ.get('SONU_TEST_SECRET'))"])
            self.assertEqual(r.output["stdout"].strip(), "None")
        finally:
            del os.environ["SONU_TEST_SECRET"]
        r = self.call("coding", "shell", "run", argv=["python3", "-c", "import time;time.sleep(5)"], timeout_s=1)
        self.assertEqual(r.status, "timeout")
        r = self.call("coding", "shell", "run", argv=["python3", "-c", "raise SystemExit(3)"])
        self.assertFalse(r.ok)
        self.assertEqual(r.output["exit_code"], 3)

    def test_container_sandbox_blocks_escape_when_available(self):
        from sonu.tools.shell import bwrap_isolates
        if not bwrap_isolates():
            self.skipTest("bubblewrap doesn't isolate here (e.g. proot on Android): process limits only")
        target = Path.home() / f"sonu-escape-{os.getpid()}"
        code = f"open({str(target)!r}, 'w').write('x')"
        r = self.call("coding", "shell", "run", argv=["python3", "-c", code])
        self.assertFalse(target.exists(), "a sandboxed program wrote outside the workspace")
        self.assertFalse(r.ok)
        r = self.call("coding", "shell", "run", argv=["python3", "-c", "open('inside.txt','w').write('ok')"])
        self.assertTrue(r.ok, r.error)
        self.assertTrue(Path(self.ws, "inside.txt").exists())

    @unittest.skipUnless(shutil.which("git"), "git not installed")
    def test_git(self):
        self.call("file", "files", "write", path="f.txt", content="x")
        self.assertTrue(self.call("coding", "git", "init").ok)
        self.assertTrue(self.call("coding", "git", "add", paths=["."]).ok)
        r = self.call("coding", "git", "commit", message="first")
        self.assertTrue(r.ok, r.error)
        self.assertIn("first", self.call("coding", "git", "log").output)
        self.assertNotIn("push", self.rt.tools.tools["git"].actions)

    def test_database_tool(self):
        self.assertTrue(self.call("database", "database", "execute", sql="CREATE TABLE t(a TEXT)").ok)
        self.assertTrue(self.call("database", "database", "execute", sql="INSERT INTO t VALUES (?)", params=["x"]).ok)
        r = self.call("database", "database", "query", sql="SELECT a FROM t")
        self.assertEqual(r.output["rows"], [["x"]])
        self.assertEqual(self.call("database", "database", "query", sql="DELETE FROM t").status, "denied")
        r = self.call("database", "database", "execute", sql=f"ATTACH '{self.rt.db_path}' AS core")
        self.assertEqual(r.status, "denied")  # SONU's own database is unreachable
        # A failing script changes nothing (one transaction).
        r = self.call("database", "database", "execute", sql="INSERT INTO t VALUES ('y'); INSERT INTO nope VALUES (1);",
                      script=True)
        self.assertFalse(r.ok)
        self.assertEqual(self.call("database", "database", "query", sql="SELECT COUNT(*) FROM t").output["rows"], [[1]])

    def test_web_allowlist(self):
        self.assertEqual(self.call("browser", "browser", "open", url="http://en.wikipedia.org/").status, "denied")
        self.assertEqual(self.call("browser", "browser", "open", url="https://evil.example.net/").status, "denied")
        self.assertEqual(self.call("browser", "http", "get", url="https://localhost/").status, "denied")

    @unittest.skipUnless(NETWORK, "set SONU_TEST_NETWORK=1 to run network tests")
    def test_browser_live(self):
        r = self.call("browser", "browser", "search", query="Hyderabad")
        self.assertTrue(r.ok, r.error)
        self.assertTrue(r.untrusted)

    def test_android_unavailable_without_opt_in(self):
        os.environ.pop("SONU_ANDROID", None)
        r = self.call("android", "android", "open_url", url="https://example.com")
        self.assertEqual(r.status, "unavailable")  # never a fake success

    def test_llm_unavailable_without_key(self):
        r = self.call("coding", "llm", "generate", prompt="hi")
        self.assertEqual(r.status, "unavailable")

    def test_guard_secret_scan(self):
        Path(self.ws, "conf.py").write_text("API_KEY = 'AIza" + "X" * 35 + "'\n")
        r = self.call("security", "guard", "scan_secrets")
        self.assertFalse(r.output["clean"])
        self.assertNotIn("X" * 35, str(r.output))

    def test_tool_registry_catalogue(self):
        names = {t["name"] for t in self.rt.tools.catalogue()}
        self.assertEqual(names, {"files", "shell", "git", "database", "memory", "guard", "http", "browser", "android",
                                 "automation", "llm"})


if __name__ == "__main__":
    unittest.main()
