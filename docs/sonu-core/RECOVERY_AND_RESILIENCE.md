# Recovery and resilience

*Code: `core/sonu/queue.py`, `worker.py`, `orchestrator.py`. Tests: `QueueTest`, `CrashRecoveryTest`.*

| Mechanism | Implementation | Status / evidence |
|---|---|---|
| **Checkpoints** | `queue.checkpoint(subtask, worker, state)` → `checkpoints` row (owner only). The generic agent checkpoints after each action; research after the search and after each page. `Hooks.resume()` returns the last state and records `resumed_from_checkpoint` | DONE: SIGKILL test proves an action completed before the crash is **not** repeated |
| **Heartbeats** | Worker session heartbeat every sweep (5 s); subtask heartbeat every lease/3 while running (extends the lease) | DONE |
| **Task leases** | `lease_owner` + `lease_expires_at`, set atomically. Fencing: complete, fail, checkpoint and heartbeat need the owner | DONE: `test_idempotency_and_fencing` |
| **Retries** | `fail(retryable)` → back to `queued` with `not_before = now + backoff(attempts)`: 2·2^(n-1) s, cap 300 s, +0–25 % jitter. Refusals (denied) are not retried | DONE: `test_retry_backoff_then_dead_letter` |
| **Timeouts** | Per subtask `timeout_s` (worker cancels; the agent stops at its next checkpoint), per tool call (60 s), per program (rlimit + wall clock) | DONE: `test_timeout_dead_letter_then_replan` |
| **Idempotency** | UNIQUE idempotency keys on tasks and subtasks; deterministic keys from the orchestrator; automation runs `auto:<id>:<n>`; learn step checks before writing; `submit(idempotency_key)` returns the existing task | DONE: `test_idempotent_submit` |
| **Duplicate prevention** | same keys plus the IMMEDIATE-transaction lease | DONE |
| **Dead-letter queue** | `dead` status + `dead_letters`; `sonu recover` lists them; `sonu requeue <subtask>` gives one more attempt | DONE |
| **Supervisor recovery** | dead step → reassign to another capable agent → re-plan once → fail (refusals fail at once) | DONE: reassignment and re-plan tests |
| **Crash recovery** | sweep: sessions without a heartbeat for 3 lease periods → `lost`, leases released (no attempt charged); expired leases → retried; every active task re-advanced | DONE: real `SIGKILL` of a worker process mid-step, then a fresh worker finishes the task |
| **Restart and resume** | All state in SQLite (WAL). Starting any worker (`sonu worker`) resumes everything: queued work, retries, automations, half-finished tasks | DONE (tested in-process and across processes) |
| **Database crash safety** | WAL + `synchronous=NORMAL`; atomic file writes (temp file + rename) | relies on SQLite guarantees |

## Recovery events

Each event is a row in `recovery_events`: `lease_expired`, `session_lost`, `retry_scheduled`, `dead_lettered`, `requeued`, `resumed_from_checkpoint`, `replanned`, `timeout`. `sonu recover` runs a sweep by hand and prints the dead letters.

## Known limits

- An agent thread that ignores cancellation keeps running in the background until its tool's own limit stops it. Python threads can't be killed. Its late result is rejected by fencing.
- A checkpoint is saved *after* an action. If the process dies between the action and the checkpoint, that one action runs again. File writes are idempotent; `git commit` would fail harmlessly with "nothing to commit". Non-idempotent external actions (Android intents) could repeat.
- On Android, if the OS kills the worker, recovery happens only when a worker starts again (Termux:Boot or by hand).
