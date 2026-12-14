# Observability and testing

*Code: `core/sonu/observability.py`. Tests: `core/tests/`.*

## Structured logging (DONE)

`Logger` writes one JSON object per line (`ts`, `level`, `event`, fields) to `$SONU_HOME/sonu.log`. The `worker` command also writes to stderr. All fields pass through the redactor. Events include `tool.call`, `task.finished`, `subtask.failed`, `recovery`, `lease.lost`, `worker.start/stop`, `http` and `api.error`.

## Metrics (DONE)

Counters and gauges live in the `metrics` table; `sonu metrics` and `GET /v1/metrics` print Prometheus text.

| Metric | Labels |
|---|---|
| sonu_tasks_submitted_total | — |
| sonu_tasks_finished_total | status |
| sonu_subtasks_total | agent, status (succeeded, retry, dead) |
| sonu_tool_calls_total | tool, status |
| sonu_reassignments_total, sonu_recoveries_total | — |

## Tracing (DONE)

Each subtask execution is a span in `spans`. Its trace id is the task id, with attributes agent, kind, subtask and status. `Tracer.trace(task_id)` lists them. Tool executions carry the same `trace_id`.

## Agent monitoring and failure detection (DONE)

- `sonu status`: recent tasks, queue counts per status, and worker sessions with their last heartbeat.
- `sonu status <task>`: subtasks with agent, attempts and errors, plus the verified result.
- Detection: lost workers (missed heartbeats), expired leases, timeouts, dead letters, failed verification checks, and recurring failures (`sonu improve analyze`).
- `sonu audit`: chain integrity (exit code 2 if broken).

## Automated tests (DONE)

Run: `cd core && python3 -m unittest discover -s tests -v`. 54 tests; 2 network tests skip unless `SONU_TEST_NETWORK=1`, and the container-escape test skips where bubblewrap does not isolate (the phone).

| File | Tests | Covers |
|---|---|---|
| test_foundation.py | 19 | migrations (once, backup, checksum, rollback, constraints, trigger SQL), redaction, secret file mode, path sandbox incl. symlinks, audit tampering, grant rules, injection wrapping, memory isolation, versions, rollback, forget, working memory, queue idempotency, fencing, backoff, dead letter, dependencies, lease expiry, checkpoints |
| test_tools.py | 12 | files (backup, no delete), permission denial recorded, shell allowlist, paths, env scrub, timeout, exit codes, git, database read-only, ATTACH refused, atomic scripts, container escape blocked (CI), web allowlist, SSRF, android/llm unavailable, secret scan, catalogue, live browser* |
| test_orchestration.py | 16 | understanding, plan validation (permission, cycle, no checks), file+memory end to end with events, python script + tests, database, unknown objective, refusal without workaround, **lying tool caught by verification**, **reassignment**, idempotent submit, automation run, security check, 12 agents, dynamic agents (no escalation, restart), message contracts, live research* |
| test_recovery_api_learning.py | 7 | **SIGKILL crash → resume from checkpoint without repeating work**, timeout → dead letter → re-plan, API auth and flow, token rule, self-improvement loop end to end, proposals can't touch security, installed skill lifecycle |

\* network tests.

**CI:** `.github/workflows/core-tests.yml` runs pyflakes, all tests with the network tests on, and an end-to-end CLI run on GitHub's free runners.

Results from tonight: see [OVERNIGHT_COMPLETION_REPORT.md](../../OVERNIGHT_COMPLETION_REPORT.md) §11–12.
