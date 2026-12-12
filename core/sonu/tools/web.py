"""HTTP API calls and a text-mode browser. HTTPS only, allow-listed hosts only, size and time limits.
Everything fetched is UNTRUSTED content (prompt-injection safe handling: data, never instructions)."""
from __future__ import annotations

import html.parser
import ipaddress
import json
import socket
import urllib.error
import urllib.parse
import urllib.request

from ..security import PermissionDenied, ValidationError
from .base import Tool, ToolContext, ToolResult, require

DEFAULT_HOSTS = ["en.wikipedia.org", "te.wikipedia.org", "api.github.com", "raw.githubusercontent.com",
                 "example.com", "www.example.com", "httpbin.org"]
MAX_BYTES = 1_000_000
UA = "SONU-Core/0.1 (+https://github.com/thousip/ultron-ai)"


def check_url(url: str, ctx: ToolContext) -> urllib.parse.ParseResult:
    if not isinstance(url, str) or len(url) > 2000:
        raise ValidationError("invalid url")
    u = urllib.parse.urlparse(url)
    if u.scheme != "https":
        raise PermissionDenied("only https URLs are allowed")
    host = (u.hostname or "").lower()
    allow = ctx.config.get("http_allow", DEFAULT_HOSTS)
    if host not in allow:
        raise PermissionDenied(f"host '{host}' is not on the allowlist")
    # No private/loopback addresses even if DNS for an allowed name is hijacked (SSRF protection).
    try:
        for info in socket.getaddrinfo(host, 443, proto=socket.IPPROTO_TCP):
            ip = ipaddress.ip_address(info[4][0])
            if ip.is_private or ip.is_loopback or ip.is_link_local or ip.is_reserved:
                raise PermissionDenied(f"{host} resolves to a private address")
    except socket.gaierror as e:
        raise ConnectionError(f"can't resolve {host}: {e}") from e
    return u


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        raise urllib.error.HTTPError(newurl, code, f"redirect to {newurl} (not followed; re-request if allowed)",
                                     headers, fp)


def fetch(url: str, ctx: ToolContext, method: str = "GET", body: bytes | None = None, headers: dict | None = None,
          timeout: float = 20) -> tuple[int, str, bytes]:
    check_url(url, ctx)
    req = urllib.request.Request(url, data=body, method=method, headers={"User-Agent": UA, **(headers or {})})
    opener = urllib.request.build_opener(_NoRedirect)
    try:
        with opener.open(req, timeout=timeout) as r:
            data = r.read(MAX_BYTES + 1)
            return r.status, r.headers.get("Content-Type", ""), data[:MAX_BYTES]
    except urllib.error.HTTPError as e:
        return e.code, e.headers.get("Content-Type", "") if e.headers else "", (e.read(MAX_BYTES) if e.fp else b"")


class HttpTool(Tool):
    name = "http"
    description = "Call allow-listed HTTPS JSON/text APIs (GET or POST JSON)."
    actions = {"get": "low", "post_json": "medium"}

    def do_get(self, args, ctx) -> ToolResult:
        (url,) = require(args, "url")
        try:
            status, ctype, data = fetch(url, ctx)
        except (ConnectionError, OSError) as e:
            return ToolResult(False, error=f"network error: {e}", status="error")
        text = data.decode("utf-8", "replace")
        out = json.loads(text) if "json" in ctype and text.strip() else text
        ok = 200 <= status < 300
        return ToolResult(ok, out, error=None if ok else f"HTTP {status}", status="ok" if ok else "error",
                          untrusted=True, evidence={"url": url, "http_status": status, "bytes": len(data)})

    def do_post_json(self, args, ctx) -> ToolResult:
        url, payload = require(args, "url", "json")
        try:
            status, ctype, data = fetch(url, ctx, "POST", json.dumps(payload).encode(),
                                        {"Content-Type": "application/json"})
        except (ConnectionError, OSError) as e:
            return ToolResult(False, error=f"network error: {e}", status="error")
        ok = 200 <= status < 300
        return ToolResult(ok, data.decode("utf-8", "replace"), error=None if ok else f"HTTP {status}",
                          status="ok" if ok else "error", untrusted=True, evidence={"url": url, "http_status": status})


class _TextExtractor(html.parser.HTMLParser):
    SKIP = {"script", "style", "noscript", "svg", "head"}

    def __init__(self, base: str):
        super().__init__(convert_charrefs=True)
        self.base, self.parts, self.links, self.title, self._skip, self._in_title = base, [], [], "", 0, False

    def handle_starttag(self, tag, attrs):
        if tag in self.SKIP:
            self._skip += 1
        if tag == "title":
            self._in_title = True
        if tag == "a":
            href = dict(attrs).get("href")
            if href and not href.startswith(("javascript:", "#", "mailto:")):
                self.links.append(urllib.parse.urljoin(self.base, href))
        if tag in ("p", "br", "li", "h1", "h2", "h3", "tr", "div"):
            self.parts.append("\n")

    def handle_endtag(self, tag):
        if tag in self.SKIP and self._skip:
            self._skip -= 1
        if tag == "title":
            self._in_title = False

    def handle_data(self, data):
        if self._in_title:
            self.title += data
        elif not self._skip:
            self.parts.append(data)

    def text(self) -> str:
        raw = "".join(self.parts)
        lines = [" ".join(ln.split()) for ln in raw.splitlines()]
        return "\n".join(ln for ln in lines if ln)


class BrowserTool(Tool):
    """Text-mode browser: fetches a page and extracts title, readable text and links. It does not run JavaScript
    (no headless Chrome on a ₹0 phone runtime); pages that need JavaScript return little text."""
    name = "browser"
    description = "Open an allow-listed web page as text (title, text, links); search Wikipedia."
    actions = {"open": "low", "search": "low"}

    def do_open(self, args, ctx) -> ToolResult:
        (url,) = require(args, "url")
        try:
            status, ctype, data = fetch(url, ctx)
        except (ConnectionError, OSError) as e:
            return ToolResult(False, error=f"network error: {e}", status="error")
        if not (200 <= status < 300):
            return ToolResult(False, error=f"HTTP {status}", status="error", evidence={"http_status": status})
        p = _TextExtractor(url)
        p.feed(data.decode("utf-8", "replace"))
        text = p.text()
        return ToolResult(True, {"url": url, "title": p.title.strip(), "text": text[:20000], "links": p.links[:100]},
                          untrusted=True, evidence={"url": url, "http_status": status, "chars": len(text)})

    def do_search(self, args, ctx) -> ToolResult:
        (query,) = require(args, "query")
        lang = args.get("lang", "en")
        if lang not in ("en", "te"):
            raise ValidationError("lang must be en or te")
        q = urllib.parse.urlencode({"action": "query", "list": "search", "srsearch": str(query)[:200], "format": "json",
                                    "srlimit": 5})
        url = f"https://{lang}.wikipedia.org/w/api.php?{q}"
        try:
            status, _, data = fetch(url, ctx)
        except (ConnectionError, OSError) as e:
            return ToolResult(False, error=f"network error: {e}", status="error")
        if status != 200:
            return ToolResult(False, error=f"HTTP {status}", status="error")
        hits = json.loads(data).get("query", {}).get("search", [])
        clean = [{"title": h["title"], "snippet": _strip_tags(h.get("snippet", "")),
                  "url": f"https://{lang}.wikipedia.org/wiki/" + urllib.parse.quote(h["title"].replace(" ", "_"))}
                 for h in hits]
        return ToolResult(bool(clean), clean, error=None if clean else "no results", status="ok" if clean else "error",
                          untrusted=True, evidence={"results": len(clean)})


def _strip_tags(s: str) -> str:
    p = _TextExtractor("")
    p.feed(s)
    return " ".join(p.text().split())
