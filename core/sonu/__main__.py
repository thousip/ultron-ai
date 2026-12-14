"""SONU Core command line.  python3 -m sonu <command> ...   (run from the core/ folder, or use ./sonu)"""
from __future__ import annotations

import argparse
import json
import os
import signal
import sys
import threading

from .observability import Logger
from .runtime import DEFAULT_HOME, Runtime, detect_runtime


def _rt(a, quiet=True) -> Runtime:
    log = Logger(path=os.path.join(a.home, "sonu.log"), stream=None if quiet else sys.stderr)
    return Runtime(home=a.home, logger=log)


def _print(obj):
    print(json.dumps(obj, indent=2, default=str, ensure_ascii=False))


def cmd_init(a):
    rt = _rt(a)
    pid = rt.create_project(a.project)
    p = rt.project(pid)
    print(f"database:  {rt.db_path}\nproject:   {p['name']} ({pid})\nworkspace: {p['workspace']}")
    _print(detect_runtime())


def cmd_run(a):
    from .worker import Worker
    rt = _rt(a, quiet=not a.verbose)
    pid = rt.project(a.project)["id"] if a.project else rt.create_project("default")
    tid = rt.orchestrator.submit(pid, a.objective, a.idempotency_key)
    print(f"task {tid} submitted")
    if a.no_wait:
        return
    w = Worker(rt, lease_s=30, poll_s=0.1)
    done = lambda: rt.orchestrator.task(tid)["status"] in ("succeeded", "failed", "cancelled")  # noqa: E731
    w.run(until=done, max_idle_s=a.timeout)
    w.run(max_idle_s=0.5)  # let the learn step finish
    t = rt.orchestrator.task(tid)
    print(f"status: {t['status']}" + (f"\nerror: {t['error']}" if t["error"] else ""))
    if t["result"]:
        _print(t["result"])
    sys.exit(0 if t["status"] == "succeeded" else 1)


def cmd_worker(a):
    from .worker import Worker, install_signal_handlers
    rt = _rt(a, quiet=False)
    w = Worker(rt, lease_s=a.lease, poll_s=a.poll)
    install_signal_handlers(w)
    print(f"worker {w.id} running (Ctrl+C to stop)", file=sys.stderr)
    w.run(max_idle_s=a.idle_exit)


def cmd_serve(a):
    from .api import make_server
    from .worker import Worker
    token = os.environ.get("SONU_API_TOKEN", "")
    srv = make_server(a.home, token, a.host, a.port, Logger(path=os.path.join(a.home, "sonu.log"), stream=None))
    w, wt = None, None
    if a.with_worker:
        w = Worker(Runtime(home=a.home, logger=Logger(path=os.path.join(a.home, "sonu.log"), stream=None)))
        wt = threading.Thread(target=w.run, daemon=True)
        wt.start()

    # SIGTERM/SIGINT stop BOTH the worker and the HTTP server (the worker's own handler alone left the server running).
    # shutdown() must run on another thread: serve_forever() is on this one.
    def _stop(signum, frame):
        if w is not None:
            w.stop.set()
        threading.Thread(target=srv.shutdown, daemon=True).start()
    signal.signal(signal.SIGTERM, _stop)
    signal.signal(signal.SIGINT, _stop)
    print(f"SONU API on http://{a.host}:{a.port}", file=sys.stderr)
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        pass
    if w is not None:   # let the worker finish its current step (leases make an interrupted step safe anyway)
        w.stop.set()
        wt.join(timeout=10)


def cmd_status(a):
    rt = _rt(a)
    if a.task:
        t = rt.orchestrator.task(a.task)
        _print(t or {"error": "not found"})
        return
    rows = rt.conn.execute("SELECT id, status, substr(objective,1,60) objective, datetime(created_at,'unixepoch')"
                           " created FROM tasks ORDER BY created_at DESC LIMIT ?", (a.n,)).fetchall()
    for r in rows:
        print(f"{r['id']}  {r['status']:<10} {r['created']}  {r['objective']}")
    print("queue:", rt.queue.counts())
    sess = rt.conn.execute("SELECT id, status, datetime(heartbeat_at,'unixepoch') hb FROM execution_sessions"
                           " ORDER BY started_at DESC LIMIT 3").fetchall()
    for s in sess:
        print(f"worker {s['id']} {s['status']} last heartbeat {s['hb']}")


def cmd_recover(a):
    from .worker import Worker
    rt = _rt(a)
    _print(Worker(rt).sweep())
    _print({"dead_letters": rt.queue.dead_letters()})


def cmd_requeue(a):
    rt = _rt(a)
    rt.queue.requeue_dead(a.subtask)
    task = rt.queue.get(a.subtask).task_id
    with __import__("sonu.db", fromlist=["tx"]).tx(rt.conn):
        rt.conn.execute("UPDATE tasks SET status='running', finished_at=NULL WHERE id=? AND status='failed'", (task,))
    print(f"requeued {a.subtask}; run `sonu worker` to process it")


def cmd_cancel(a):
    print("cancelled" if _rt(a).orchestrator.cancel(a.task) else "not active")


def cmd_memory(a):
    rt = _rt(a)
    pid = rt.project(a.project)["id"]
    if a.action == "search":
        for m in rt.memory.search(pid, a.text):
            print(f"[{m.kind}{'' if m.trusted else ', untrusted'}] {m.key} v{m.version}: {m.content[:200]}")
    elif a.action == "remember":
        key, _, content = a.text.partition("=")
        m = rt.memory.remember(pid, key.strip(), content.strip(), kind="long", source="user")
        print(f"{m.key} v{m.version}")
    elif a.action == "history":
        for m in rt.memory.history(pid, a.text):
            print(f"v{m.version} {m.source}: {m.content[:200]}")


def cmd_agents(a):
    rt = _rt(a)
    for name, s in rt.agents.specs.items():
        perms = ", ".join(f"{t}.{x}" for t, x, _ in rt.permissions.of(name))
        print(f"{name:<11} {s.kind:<8} {s.role}\n            {s.description}\n            perms: {perms}")


def cmd_agent_create(a):
    rt = _rt(a)
    perms = [tuple(p.split(".", 1)) for p in a.perms.split(",")]
    s = rt.agents.create_dynamic(a.name, a.role, a.description, perms, a.based_on, "user")
    print(f"created {s.name} with {perms}")


def cmd_tools(a):
    for t in _rt(a).tools.catalogue():
        avail = "available" if t["available"] else f"UNAVAILABLE: {t['unavailable_reason']}"
        print(f"{t['name']:<11} {avail}\n            {t['description']}\n            actions: {t['actions_json']}")


def cmd_grant(a):
    _rt(a).permissions.grant(a.agent, a.tool, a.action, "user", None)
    print("granted")


def cmd_revoke(a):
    print(f"revoked {_rt(a).permissions.revoke(a.agent, a.tool, a.action, 'user')} row(s)")


def cmd_audit(a):
    rt = _rt(a)
    ok, n, msg = rt.audit.verify()
    print(f"audit chain: {'INTACT' if ok else 'BROKEN'} ({n} events) {msg}")
    for r in rt.conn.execute("SELECT datetime(ts,'unixepoch') t, actor, action, target, decision FROM audit_events"
                             " ORDER BY id DESC LIMIT ?", (a.n,)):
        print(f"{r['t']} {r['decision']:<5} {r['actor']:<14} {r['action']:<18} {r['target']}")
    sys.exit(0 if ok else 2)


def cmd_improve(a):
    rt = _rt(a)
    if a.action == "analyze":
        _print(rt.learning.analyze())
    elif a.action == "propose":
        print("proposals:", rt.learning.propose())
    elif a.action == "list":
        for s in rt.learning.skills():
            print(f"#{s['id']} {s['name']}@{s['version']} {s['status']:<9} {s['source']:<17} {s['description'][:70]}")
    elif a.action == "evaluate":
        print("passed" if rt.learning.evaluate(int(a.id)) else "REJECTED (see `improve list`)")
    elif a.action == "activate":
        rt.learning.activate(int(a.id), "user")
        print("activated")
    elif a.action == "retire":
        rt.learning.retire(int(a.id), "user")
        print("retired")


def cmd_skill(a):
    from .skills import SkillStore, discover
    rt = _rt(a)
    if a.action == "discover":
        for p in discover():
            print(p)
    elif a.action == "install":
        print(f"installed as skill #{SkillStore(rt).install(a.path)} (status: proposed; next: improve evaluate)")


def cmd_metrics(a):
    print(_rt(a).metrics.prometheus(), end="")


def cmd_capabilities(a):
    from .planner import TEMPLATES
    for name, rx, _ in TEMPLATES:
        print(f"{name:<15} {rx[:110]}")


def cmd_secret(a):
    from .security import SecretStore
    s = SecretStore(os.path.join(a.home, "secrets.env"))
    if a.action == "set":
        import getpass
        s.put(a.name, getpass.getpass(f"{a.name}: "))
        print("saved (file mode 600)")
    else:
        print("\n".join(s.names()) or "(none)")


def main(argv=None):
    ap = argparse.ArgumentParser(prog="sonu", description="SONU Core: persistent multi-agent runtime")
    ap.add_argument("--home", default=str(DEFAULT_HOME), help="data folder (default ~/.sonu or $SONU_HOME)")
    sub = ap.add_subparsers(dest="cmd", required=True)

    p = sub.add_parser("init"); p.add_argument("--project", default="default"); p.set_defaults(f=cmd_init)
    p = sub.add_parser("run"); p.add_argument("objective"); p.add_argument("--project")
    p.add_argument("--idempotency-key"); p.add_argument("--no-wait", action="store_true")
    p.add_argument("--timeout", type=float, default=120); p.add_argument("-v", "--verbose", action="store_true")
    p.set_defaults(f=cmd_run)
    p = sub.add_parser("worker"); p.add_argument("--lease", type=float, default=30); p.add_argument("--poll", type=float,
                                                                                                    default=1.0)
    p.add_argument("--idle-exit", type=float); p.set_defaults(f=cmd_worker)
    p = sub.add_parser("serve"); p.add_argument("--host", default="127.0.0.1"); p.add_argument("--port", type=int,
                                                                                               default=8765)
    p.add_argument("--with-worker", action="store_true"); p.set_defaults(f=cmd_serve)
    p = sub.add_parser("status"); p.add_argument("task", nargs="?"); p.add_argument("-n", type=int, default=10)
    p.set_defaults(f=cmd_status)
    p = sub.add_parser("recover"); p.set_defaults(f=cmd_recover)
    p = sub.add_parser("requeue"); p.add_argument("subtask"); p.set_defaults(f=cmd_requeue)
    p = sub.add_parser("cancel"); p.add_argument("task"); p.set_defaults(f=cmd_cancel)
    p = sub.add_parser("memory"); p.add_argument("action", choices=["search", "remember", "history"])
    p.add_argument("text"); p.add_argument("--project", default="default"); p.set_defaults(f=cmd_memory)
    p = sub.add_parser("agents"); p.set_defaults(f=cmd_agents)
    p = sub.add_parser("agent-create"); p.add_argument("name"); p.add_argument("--based-on", required=True)
    p.add_argument("--perms", required=True, help="tool.action,tool.action"); p.add_argument("--role", default="Specialist")
    p.add_argument("--description", default="Dynamic specialist"); p.set_defaults(f=cmd_agent_create)
    p = sub.add_parser("tools"); p.set_defaults(f=cmd_tools)
    p = sub.add_parser("grant"); p.add_argument("agent"); p.add_argument("tool"); p.add_argument("action")
    p.set_defaults(f=cmd_grant)
    p = sub.add_parser("revoke"); p.add_argument("agent"); p.add_argument("tool"); p.add_argument("action")
    p.set_defaults(f=cmd_revoke)
    p = sub.add_parser("audit"); p.add_argument("-n", type=int, default=20); p.set_defaults(f=cmd_audit)
    p = sub.add_parser("improve"); p.add_argument("action", choices=["analyze", "propose", "list", "evaluate",
                                                                     "activate", "retire"])
    p.add_argument("id", nargs="?"); p.set_defaults(f=cmd_improve)
    p = sub.add_parser("skill"); p.add_argument("action", choices=["discover", "install"]); p.add_argument("path", nargs="?")
    p.set_defaults(f=cmd_skill)
    p = sub.add_parser("metrics"); p.set_defaults(f=cmd_metrics)
    p = sub.add_parser("capabilities"); p.set_defaults(f=cmd_capabilities)
    p = sub.add_parser("secret"); p.add_argument("action", choices=["set", "list"]); p.add_argument("name", nargs="?")
    p.set_defaults(f=cmd_secret)
    a = ap.parse_args(argv)
    try:
        a.f(a)
    except Exception as e:
        from .security import REDACTOR
        print(f"error: {REDACTOR(str(e))}", file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
