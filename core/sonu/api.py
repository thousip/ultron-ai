"""Small HTTP API so the ULTRON app (or another device) can hand objectives to SONU Core.

- Listens on 127.0.0.1 by default; every request except /v1/health needs `Authorization: Bearer <SONU_API_TOKEN>`.
- Token compared in constant time; the server refuses to start without a token of at least 24 characters.
- JSON bodies are size-limited (64 KB) and validated; errors never include stack traces or secrets.

Endpoints:
  GET  /v1/health                    -> {"ok": true}
  GET  /v1/projects                  -> projects
  POST /v1/projects {name}           -> {"project_id"}
  POST /v1/objectives {project, objective, idempotency_key?} -> {"task_id"}
  GET  /v1/tasks/<id>                -> task with subtasks and verified result
  POST /v1/tasks/<id>/cancel         -> {"cancelled": bool}
  GET  /v1/metrics                   -> Prometheus text
"""
from __future__ import annotations

import hmac
import json
import re
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from .runtime import Runtime
from .security import SecurityError, ValidationError

MAX_BODY = 64 * 1024


def make_server(home: str, token: str, host: str = "127.0.0.1", port: int = 8765, logger=None) -> ThreadingHTTPServer:
    if not token or len(token) < 24:
        raise SecurityError("SONU_API_TOKEN must be set (at least 24 characters)")
    lock = threading.Lock()   # one Runtime (one SQLite connection) shared by request threads
    rt = Runtime(home=home, logger=logger)

    class Handler(BaseHTTPRequestHandler):
        server_version = "SONU"

        def log_message(self, fmt, *args):
            if logger:
                logger.info("http", path=self.path.split("?")[0], status=args[1] if len(args) > 1 else None)

        def _send(self, code: int, body, ctype="application/json"):
            data = body.encode() if isinstance(body, str) else json.dumps(body, default=str).encode()
            self.send_response(code)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(data)))
            self.send_header("X-Content-Type-Options", "nosniff")
            self.end_headers()
            self.wfile.write(data)

        def _authorized(self) -> bool:
            got = self.headers.get("Authorization", "")
            return hmac.compare_digest(got.encode(), f"Bearer {token}".encode())

        def _body(self) -> dict:
            n = int(self.headers.get("Content-Length") or 0)
            if n > MAX_BODY:
                raise ValidationError("body too large")
            data = json.loads(self.rfile.read(n) or b"{}")
            if not isinstance(data, dict):
                raise ValidationError("body must be a JSON object")
            return data

        def _route(self, method: str):
            path = self.path.split("?")[0]
            if path == "/v1/health":
                return self._send(200, {"ok": True})
            if not self._authorized():
                with lock:
                    rt.audit.record("api", "api.auth", path, "deny", None, {"ip": self.client_address[0]})
                return self._send(401, {"error": "unauthorized"})
            try:
                with lock:
                    if method == "GET" and path == "/v1/projects":
                        return self._send(200, rt.projects())
                    if method == "POST" and path == "/v1/projects":
                        return self._send(201, {"project_id": rt.create_project(self._body().get("name", ""))})
                    if method == "POST" and path == "/v1/objectives":
                        b = self._body()
                        pid = rt.project(str(b.get("project", "")))["id"]
                        tid = rt.orchestrator.submit(pid, b.get("objective", ""), b.get("idempotency_key"), "api")
                        return self._send(202, {"task_id": tid})
                    m = re.fullmatch(r"/v1/tasks/([0-9a-f]{12})", path)
                    if method == "GET" and m:
                        t = rt.orchestrator.task(m.group(1))
                        return self._send(200 if t else 404, t or {"error": "not found"})
                    m = re.fullmatch(r"/v1/tasks/([0-9a-f]{12})/cancel", path)
                    if method == "POST" and m:
                        return self._send(200, {"cancelled": rt.orchestrator.cancel(m.group(1), "api")})
                    if method == "GET" and path == "/v1/metrics":
                        return self._send(200, rt.metrics.prometheus(), "text/plain; version=0.0.4")
                return self._send(404, {"error": "not found"})
            except (ValidationError, json.JSONDecodeError) as e:
                return self._send(400, {"error": str(e)[:300]})
            except SecurityError as e:
                return self._send(403, {"error": str(e)[:300]})
            except Exception as e:  # no stack traces to clients
                if logger:
                    logger.error("api.error", error=f"{type(e).__name__}: {e}")
                return self._send(500, {"error": "internal error"})

        def do_GET(self):
            self._route("GET")

        def do_POST(self):
            self._route("POST")

    srv = ThreadingHTTPServer((host, port), Handler)
    srv.rt = rt
    return srv
