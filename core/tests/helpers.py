import os
import shutil
import tempfile
import time
import unittest

from sonu.runtime import Runtime
from sonu.worker import Worker

NETWORK = os.environ.get("SONU_TEST_NETWORK") == "1"


class RtCase(unittest.TestCase):
    """A fresh SONU home (database + workspaces) per test."""

    def setUp(self):
        self.tmp = tempfile.mkdtemp(prefix="sonu-test-")
        self.rt = Runtime(home=self.tmp, environ={})
        self.pid = self.rt.create_project("test")
        self.ws = self.rt.project(self.pid)["workspace"]

    def tearDown(self):
        self.rt.close()
        shutil.rmtree(self.tmp, ignore_errors=True)

    def run_task(self, objective: str, timeout: float = 60, project=None) -> dict:
        tid = self.rt.orchestrator.submit(project or self.pid, objective)
        return self.wait(tid, timeout)

    def wait(self, tid: str, timeout: float = 60) -> dict:
        w = Worker(self.rt, lease_s=5, poll_s=0.02)
        end = time.time() + timeout
        w.run(until=lambda: self.rt.orchestrator.task(tid)["status"] in ("succeeded", "failed", "cancelled")
              or time.time() > end, max_idle_s=timeout)
        w.run(max_idle_s=0.3)
        return self.rt.orchestrator.task(tid)

    def ctx(self, agent="file"):
        return self.rt.context_for(self.pid, agent)
