"""Optional language model (Gemini free tier). Needs GEMINI_API_KEY; without it the tool reports "unavailable".

Rules (from D19/D21): the model never chooses tools or permissions directly. Whatever it returns is UNTRUSTED text;
the planner only accepts it after strict validation against the plan schema and the agent catalogue.
"""
from __future__ import annotations

import json
import urllib.error
import urllib.request

from ..security import ValidationError
from .base import Tool, ToolContext, ToolResult, require

BASE = "https://generativelanguage.googleapis.com/v1beta/models/"
DEFAULT_MODEL = "gemini-flash-latest"   # same default as the ULTRON app (cloud/GeminiRequest.kt)


def generate(prompt: str, api_key: str, model: str = DEFAULT_MODEL, timeout: float = 40, json_mode: bool = False) -> str:
    body = {"contents": [{"role": "user", "parts": [{"text": prompt}]}],
            "generationConfig": {"maxOutputTokens": 2048, "temperature": 0.2}}
    if json_mode:
        body["generationConfig"]["responseMimeType"] = "application/json"
    req = urllib.request.Request(f"{BASE}{model}:generateContent", data=json.dumps(body).encode(), method="POST",
                                 headers={"Content-Type": "application/json", "x-goog-api-key": api_key})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            data = json.loads(r.read())
    except urllib.error.HTTPError as e:
        msg = ""
        try:
            msg = json.loads(e.read()).get("error", {}).get("message", "")
        except Exception:
            pass
        raise ConnectionError(f"Gemini HTTP {e.code}: {msg[:300]}") from None
    cands = data.get("candidates") or []
    if not cands:
        raise ConnectionError(f"Gemini returned no answer ({data.get('promptFeedback', {})})")
    return "".join(p.get("text", "") for p in cands[0].get("content", {}).get("parts", []))


class LlmTool(Tool):
    name = "llm"
    description = "Ask the optional cloud language model (Gemini). Output is untrusted text."
    actions = {"generate": "medium"}

    def __init__(self, secrets):
        self.secrets = secrets

    def available(self):
        return (True, None) if self.secrets.get("GEMINI_API_KEY") else (False, "GEMINI_API_KEY is not set")

    def do_generate(self, args, ctx: ToolContext) -> ToolResult:
        (prompt,) = require(args, "prompt")
        if not isinstance(prompt, str) or not prompt.strip() or len(prompt) > 30000:
            raise ValidationError("prompt must be 1-30000 characters")
        key = self.secrets.get("GEMINI_API_KEY")
        try:
            text = generate(prompt, key, ctx.config.get("llm_model", DEFAULT_MODEL))
        except (ConnectionError, OSError) as e:
            return ToolResult(False, error=str(e), status="error")
        return ToolResult(bool(text.strip()), text, error=None if text.strip() else "empty answer",
                          status="ok" if text.strip() else "error", untrusted=True)
