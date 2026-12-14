# Security architecture

*Code: `core/sonu/security.py`, `tools/*`, `api.py`, `learning.py`. Tests: `SecurityTest`, `ToolTest`, `EndToEndTest.test_refused_action_fails_without_workaround`, `SelfImprovementTest`, `ApiTest`.*

## Authentication (DONE for the API)

- `sonu serve` requires `SONU_API_TOKEN` (≥ 24 characters, otherwise it refuses to start). Every endpoint except `/v1/health` needs `Authorization: Bearer <token>`, compared in constant time. Failures are audited.
- It binds to `127.0.0.1` by default. Exposing it beyond the device needs a TLS reverse proxy (not provided).
- The CLI trusts the local Unix user (whoever can run it can read `~/.sonu`).

## Authorization: agent permissions (DONE)

- `permissions(agent, tool, action|*, project_id|NULL)`. `ToolRegistry.invoke` checks it **before every call**, and the plan validator checks it before a plan is accepted (two layers).
- **Only `user` or `system` may grant or revoke.** An agent trying to grant is refused and audited. `security.*` is in `FORBIDDEN` and can't be granted at all.
- Dynamic agents get at most a subset of an existing agent's permissions.
- Self-improvement can change only `timeout_s`, `max_attempts` and `max_sources`, within bounds. Activation is user-only and needs a passing test run. Agents can't change permissions, secrets, allowlists, authentication or code.

## Secrets (DONE)

- Sources: environment, then `~/.sonu/secrets.env`, written with mode 600. **Refused if group or other can read it.**
- Every value read is registered with the redactor. Logs, audit details, tool records, messages, memory and errors all pass through `REDACTOR`, which also masks Google, GitHub and OpenAI key shapes, private-key blocks, `password=…`-style text and secret-named JSON keys.
- Programs run by the shell tool get a scrubbed environment (tested). `git` runs with `GIT_CONFIG_NOSYSTEM` and hooks disabled.
- No secret is in the repo; `.env.example` holds empty placeholders only.

## Input validation (DONE)

Objective ≤ 4000 characters with control characters stripped. Ids by regex. Paths through `safe_path`, which refuses absolute paths, `..`, and symlinks leading outside. SQL through `DatabaseTool._check`, which refuses ATTACH, DETACH, extensions, PRAGMAs and VACUUM INTO; queries open the file read-only at the SQLite level. URLs: https only, host allowlist, private, loopback and link-local addresses refused (SSRF), redirects not followed. API bodies ≤ 64 KB.

## Sandboxing (PARTIAL)

| Operation | Control |
|---|---|
| files | workspace only; no delete; overwrite needs `overwrite=true` and keeps a copy in `.sonu-trash/`; atomic writes |
| shell | allowlist, argv only, scrubbed env, rlimits, timeout; bubblewrap only if its self-test proves isolation. **On this phone (proot) it does not, so this is process-level only** |
| git | workspace must be its own repository root; no push, force or branch deletion |
| database | the project's own file; SONU's database unreachable |
| http/browser | allowlist; untrusted output |
| android | off unless `SONU_ANDROID=1`; https URLs only; banking and payment packages refused |

## Prompt injection and untrusted output (DONE)

- Every tool result has an `untrusted` flag (web, file contents, command output, DB rows).
- Untrusted text is **never parsed for commands**. Plans come from templates over the **user's own objective**, never from fetched text. The LLM planner, when enabled, receives memory only inside `Untrusted.wrap()` markers, and its output must pass the same validator (known agents, permitted actions, acyclic, checks required).
- `injection_flags()` detects common patterns. The research agent reports flagged sources in its report and result. Untrusted memory is stored with `trusted = 0` and wrapped whenever it is put into context.
- The wrapper can't be closed early by the content (tested).

## Audit logging (DONE)

`audit_events` is append-only (SQLite triggers abort UPDATE and DELETE) and **hash-chained** (each row's SHA-256 covers the previous hash). `sonu audit` verifies the chain; a tampered row is detected (tested by dropping the trigger and editing a row). Logged: permission grants and denials, medium and high-risk tool calls, task submission and completion, reassignments, re-plans, skill proposals, evaluations and activations, worker start, API auth failures.

## Threat model

| Threat | Mitigation | Residual risk |
|---|---|---|
| Malicious web page tells the agent to exfiltrate keys | untrusted flag, no command parsing, redaction, allowlisted hosts only | LLM planner (off by default) could be misled by wrapped memory; its plans are still validated |
| Agent escapes the workspace | safe_path, shell argument checks, git root check | `python3` on the allowlist can reach the whole user account: process-level sandbox only (**known gap**) |
| Privilege escalation via dynamic agents or self-improvement | subset rule; tuning whitelist; user-only activation; audit | — |
| Tampering with the history | hash chain + triggers | someone with file access can rewrite the whole chain consistently; keep off-device copies of the head hash (manual) |
| Stolen API token | localhost bind, constant-time compare, audit | no rate limiting (**NOT IMPLEMENTED**) |
| Secrets in logs | redactor everywhere | an unknown secret format that isn't registered through SecretStore |
| Destructive actions | no delete tools, overwrite backups, no git push, no irreversible migrations | — |
