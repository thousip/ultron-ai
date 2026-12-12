# Tool and skill architecture

*Code: `core/sonu/tools/`, `skills.py`, `learning.py`, `core/skills/`. Tests: `ToolTest`, `SelfImprovementTest`.*

## Tool interface (DONE)

```python
class Tool:
    name: str; description: str
    actions: dict[str, "low" | "medium" | "high"]
    def available(self) -> (bool, reason)
    def do_<action>(self, args: dict, ctx: ToolContext) -> ToolResult
ToolResult(ok, output, error, status = ok|error|timeout|unavailable|denied, untrusted, evidence)
ToolContext(project_id, workspace, agent, subtask_id, trace_id, config, services)
```

`ToolRegistry.invoke(tool, action, args, ctx)` is the **only** way agents reach tools:

1. unknown tool or action → error
2. permission check → `denied`
3. `available()` → `unavailable` with its reason
4. run with a time limit; any exception becomes an error result
5. audit (medium and high risk, and all refusals)
6. `tool_executions` row (arguments and output redacted)
7. metric and log line

A failure is always reported as a failure: no tool returns a made-up success.

## Adapters

| Tool | Actions (risk) | Status |
|---|---|---|
| files | read, list, stat, exists (low); write, mkdir, move (medium) | DONE |
| shell | run (high) | DONE (sandbox PARTIAL, see Security) |
| git | status, log, diff (low); init, add, commit (medium) | DONE |
| database | query, tables (low); execute (medium) | DONE |
| memory | remember, recall, search, history (low) | DONE |
| guard | verify_audit, scan_secrets, scan_injection, permissions (low) | DONE |
| http (API integrations) | get (low); post_json (medium) | DONE (live test with Wikipedia) |
| browser | open, search (low): text mode, no JavaScript | PARTIAL: no headless browser at ₹0 on the phone |
| android | status (low); notify (medium); open_url, launch_app (high) | UNVERIFIED: code path not run on the phone tonight (would open apps); unavailable everywhere else, tested |
| automation | list (low); schedule, cancel (medium) | DONE |
| llm (Gemini) | generate (medium) | UNVERIFIED: no API key in this environment; reports "unavailable" without one (tested) |

**Adding a tool:** subclass `Tool`, add it to `builtin_tools()`, then grant actions to agents in `agents/specialists.py` (or `sonu grant <agent> <tool> <action>`). It shows up in `sonu tools` and the `tools` table on the next start.

## Skills (DONE)

A skill is an installable **plan template** in JSON (example: `core/skills/daily_note.json`):

- `trigger`: an anchored regex with named groups, ≤ 300 characters
- `steps` and `checks`, using `{group}` / `{group_slug}` placeholders
- an `example` objective

Its lifecycle:

```
discover (core/skills/*.json)   ->  install (status proposed, versioned)
  -> evaluate: the example must produce a plan that passes the validator, AND the regression suite must pass -> tested
  -> activate: user only -> active (the previous active version is retired) -> used by the planner for objectives
     no built-in template understands
```

A skill has **no permissions of its own**: its steps run as the named agents, so the validator rejects any action those agents lack. Skill text mentioning permissions, grants, secrets or allowlists is refused at install.

CLI: `sonu skill discover`, `sonu skill install <file>`, `sonu improve evaluate <id>`, `sonu improve activate <id>`.

## Self-improvement (DONE)

`sonu improve analyze` groups recent tool failures by tool action and error class, and strategies by failure count. `propose` creates tuning proposals for recurring timeout, network and error failures. These change only `timeout_s` and `max_attempts`, within bounds, and duplicates are not created. Then `evaluate` runs the regression suite, and `activate` (user only) applies it. Active tuning is applied when steps are queued (tested: `max_attempts` 3 → 4). Every step is audited and versioned; `retire` reverts.

Not implemented: agents writing new code or new skills automatically, and A/B evaluation of alternative strategies against live objectives.
