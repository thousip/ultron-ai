# Overnight completion report: SONU Core

**Branch:** `overnight-autonomous-implementation` (pushed; `main` untouched) · **Date:** 2026-12-12 · **Labels:** DONE = built and tested · PARTIAL · UNVERIFIED = built, not tested · NOT IMPLEMENTED

## 1. Executive summary

I built **SONU Core** (`core/`): a working multi-agent runtime that takes an objective in plain English and runs the whole cycle: understand, plan, delegate to specialist agents, run tools, **independently verify** the result, learn, and complete. All state lives in SQLite. Work survives a crashed worker: a test kills a real worker process with `SIGKILL` mid-step, and a new worker finishes the task without repeating the work already done.

It is plain Python with no extra packages (₹0). It runs here on the phone (proot Ubuntu) and on GitHub's free runners. The ULTRON Android app was **not changed**. Connecting the app to Core is the main thing still missing (§15).

**Tests:** 54 automated tests. Locally 51 pass and 3 are skipped: 2 need the network (both pass when switched on), 1 needs a real container sandbox, which this phone can't provide. CI on GitHub's free runner: **all 54 pass, none skipped** (run 48962143538).

## 2. Repository audit findings

- The app is Kotlin/Compose v0.15 (build #49 green). It's built only in GitHub CI; there's no Android SDK on the phone. 39 JVM unit-test files; the phone checklist for v0.15 is still pending.
- The existing "agents" (`AgentScheduler`) are a fixed, read-only catalogue (D13). Planning is deterministic, and Gemini never chooses actions (D19, D21).
- There was no database, persistent queue, crash recovery or server-side runtime.
- Available here: Python 3.14, SQLite 3.46 with FTS5, git, gh, Termux `am`. bubblewrap is installed but **does not isolate under proot** (measured: a write outside the sandbox succeeded; that test file was deleted).
- Decision **D24** (added to `docs/decisions.md`): build Core in Python + SQLite in `core/`, leaving the app alone.

## 3. The 11 documents (`docs/sonu-core/`)

SYSTEM_ARCHITECTURE · MULTI_AGENT_ARCHITECTURE · AGENT_COMMUNICATION · EXECUTION_RUNTIME · DATABASE_SCHEMA · MEMORY_ARCHITECTURE · SECURITY_ARCHITECTURE · RECOVERY_AND_RESILIENCE · TOOL_AND_SKILL_ARCHITECTURE · OBSERVABILITY_AND_TESTING · IMPLEMENTATION_AND_DEPLOYMENT. Each describes the code as built, with status labels and test names.

## 4–10. Feature-by-feature completion table

| # | Feature | Status | Where | Evidence |
|---|---|---|---|---|
| 4 | Orchestrator, full OBJECTIVE→COMPLETE cycle | DONE | `orchestrator.py` | `test_file_and_memory`, CLI runs |
| 4 | Understanding (multi-part objectives, quote-safe) | DONE (English only) | `planner.py` | `PlannerTest` |
| 4 | Deterministic planner, 18 templates, plan validator | DONE | `planner.py` | `test_plan_validation` |
| 4 | LLM planner (Gemini), validated | UNVERIFIED (no key here) | `planner.py`, `tools/llm.py` | unavailable path tested |
| 4 | Success needs verification, not a tool's "ok" | DONE | `verify.py` | `test_tool_success_is_not_trusted_without_verification` |
| 5 | SQLite schema, 3 migrations, checksums, backups, rollback | DONE | `db.py`, `migrations/` | `MigrationTest` (5 tests) |
| 5 | Project-scoped versioned memory + FTS5 search | DONE | `memory.py` | `MemoryTest` (4 tests) |
| 6 | 12 specialist agents with permissions and contracts | DONE | `agents/` | `test_twelve_builtin_agents` |
| 6 | Dynamic agents (subset of permissions, survive restart) | PARTIAL (created by user/CLI, not by the planner itself) | `agents/base.py` | `test_dynamic_agent_no_escalation_and_persistence` |
| 6 | Reassigning a failed step to another capable agent | DONE | `orchestrator._handle_dead` | `test_failed_step_is_reassigned_to_another_capable_agent` |
| 7 | Durable messages with enforced contracts | DONE (some topics have no sender yet) | `messaging.py` | `test_message_contracts` |
| 8 | Persistent queue, leases, heartbeats, dependencies | DONE | `queue.py` | `QueueTest` |
| 8 | Background worker, multiple processes | DONE (Linux); phone boot UNVERIFIED | `worker.py`, `deploy/` | background CLI run below |
| 8 | Recurring automations | DONE | `automations`, `worker.run_automations` | `test_automation_runs_in_background` |
| 9 | Least-privilege permissions, only the user/system grants | DONE | `security.py` | `test_only_user_or_system_grants`, `test_permission_is_enforced_and_recorded` |
| 9 | Secrets (env / 600 file) + redaction everywhere | DONE | `security.py` | `test_redaction`, `test_secret_file_must_be_private` |
| 9 | Hash-chained append-only audit trail | DONE | `security.Audit` | `test_audit_chain_detects_tampering` |
| 9 | Prompt-injection handling (untrusted flags and wrapping) | DONE | `security.Untrusted` | `test_untrusted_content`, research flags |
| 9 | Shell sandbox | DONE on Linux/CI (bubblewrap, escape test passes); PARTIAL on the phone (process limits only) | `tools/shell.py` | `test_shell_controls`, `test_container_sandbox_blocks_escape_when_available` (CI) |
| 9 | API auth (bearer token, localhost) | DONE (no rate limit) | `api.py` | `ApiTest` |
| 10 | Checkpoint resume after SIGKILL | DONE | `worker.Hooks` | `test_killed_worker_resumes_from_checkpoint` |
| 10 | Retries with backoff, timeouts, dead letters, re-plan | DONE | `queue.py`, `orchestrator.py` | `test_retry_backoff_then_dead_letter`, `test_timeout_dead_letter_then_replan` |
| 10 | Idempotency and duplicate prevention | DONE | unique keys | `test_idempotent_submit`, `test_idempotency_and_fencing` |
| — | Tools: files, shell, git, database, memory, guard, http, automation | DONE | `tools/` | `ToolTest` |
| — | Browser | PARTIAL (text only, no JavaScript) | `tools/web.py` | live research test |
| — | Android tool | UNVERIFIED (deliberately not run on the phone) | `tools/device.py` | unavailable path tested |
| — | Self-improvement (analyse → propose → test → user activates) | DONE | `learning.py` | `test_analyze_propose_evaluate_activate`, `test_proposals_cannot_touch_security` |
| — | Installable skills | DONE | `skills.py`, `core/skills/` | `test_installed_skill` |
| — | Logs, metrics, traces | DONE | `observability.py` | metrics output below |
| — | ULTRON app ↔ Core bridge | NOT IMPLEMENTED | — | — |
| — | Telugu objectives in Core | NOT IMPLEMENTED | — | — |

## 11. Build results

- Lint: `pyflakes sonu tests` reports nothing (run locally with a downloaded pyflakes wheel; CI installs it).
- `python3 -m compileall`: OK.
- The Android APK was not rebuilt: the app didn't change, and `build.yml` runs only on pushes to `main`.

## 12. Test results (actual)

**Local (phone, proot Ubuntu, Python 3.14):** `python3 -m unittest discover -s tests` → `OK (skipped=3)`, 54 tests. The network tests were run separately with `SONU_TEST_NETWORK=1` → both OK (live Wikipedia research took 34 s).

**Manual end-to-end runs (CLI, real workspace):**

- "create a python script called greet that prints 'Namaste SONU' then commit with message 'add greet'" → succeeded. Verification `full`: file content, script run, unit test run and git commit all re-checked.
- "research Telugu language" → succeeded. 2 Wikipedia sources, a report file, and memory saved as untrusted. The first run's summary picked up Wikipedia boilerplate; I fixed the filter and the live test passed afterwards.
- `run --no-wait`, then a separate `worker` process → succeeded. `status`, `memory search`, `audit` (chain INTACT, 58 events) and `metrics` all checked.

**GitHub CI (`SONU Core tests`):**

- Run 48961275023: **FAILED**, 5 tests. Cause: on GitHub's runner bubblewrap *does* isolate, and my sandbox layout mounted `/tmp` over the workspace. That's a real bug the phone couldn't reveal. Fixed in 923ff01, which also added an escape test.
- Run 48962143538 (commit 923ff01): **SUCCESS**. Lint OK · `Ran 54 tests … OK` with **nothing skipped** (live network tests and `test_container_sandbox_blocks_escape_when_available` included) · end-to-end CLI run `status: succeeded` · `audit chain: INTACT (67 events)`.

## 13. Known bugs and limits

- `python3` is on the default shell allowlist. Without a working container sandbox (as on this phone), code run by the coding and testing agents has the user account's full access.
- A checkpoint is saved *after* an action. A crash in the gap repeats that one action (harmless for file writes; Android intents could repeat).
- An agent thread that ignores cancellation runs on until its tool's limit stops it. Its late result is rejected.
- No API rate limiting. `memory.prune()` isn't scheduled. Some message topics have contracts but no sender.
- Research summaries are extractive (first sentences of the first good paragraph). There's no LLM summarising unless you add a key.

## 14. Unverified functionality

The Android tool on the phone · Termux:Boot autostart · the systemd unit on a VM · LLM planner and LLM tool with a real Gemini key · Bubblewrap isolation is verified in CI.

## 15. Incomplete tasks

1. Kotlin bridge: ULTRON app → `POST /v1/objectives` → speak the verified result.
2. Telugu understanding in Core.
3. The planner creating dynamic agents on its own.
4. Strategy A/B evaluation in self-improvement; semantic memory search.

## 16. Exact resume commands

```sh
cd ~/ultron && git checkout overnight-autonomous-implementation && git pull
cd core
python3 -m unittest discover -s tests -v                  # expect OK (skipped=3)
./sonu.sh init                                            # creates ~/.sonu
./sonu.sh run "create a file notes/hello.txt with hi then remember that SONU Core works"
./sonu.sh run "research Godavari river"
./sonu.sh status ; ./sonu.sh audit ; ./sonu.sh capabilities
gh run list --branch overnight-autonomous-implementation --limit 3   # CI results
```

Progress log: `core/PROGRESS.md`. Merging to `main` is your decision. Nothing was merged.

## 17. Next-morning priorities

1. Try the resume commands above on the phone yourself (about 5 minutes).
2. Decide: merge `core/` to main as-is (it doesn't affect the APK), or wait for the bridge.
3. Build the Kotlin bridge (priority 1 in IMPLEMENTATION_AND_DEPLOYMENT.md), then phone-test it together with the pending v0.15 checklist.
4. Optional: `./sonu.sh secret set GEMINI_API_KEY`, then test the LLM planner.
