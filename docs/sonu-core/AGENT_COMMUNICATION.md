# Agent communication

*Code: `core/sonu/messaging.py`, `orchestrator.py`, `worker.py`. Tests: `AgentsTest.test_message_contracts`, `EndToEndTest.test_file_and_memory`.*

## Transport (DONE)

Messages are rows in the SQLite `messages` table, so a worker crash never loses them.

| Field | Meaning |
|---|---|
| `sender`, `recipient` | agent names; recipient `*` = broadcast event |
| `kind` | `request`, `result`, `event`, `error` |
| `topic` | must be a known contract (below) |
| `correlation_id`, `task_id` | link messages to a conversation or task |
| `body_json` | redacted JSON, ≤ 64 KB |
| `trusted` | 0 = the body carries outside content (web, files, tool output) |
| `acked_at` | set by `ack()`; `inbox()` shows only unacknowledged messages |

## Contracts (DONE)

`MessageBus.send` refuses unknown topics, a wrong kind for the topic, and missing fields.

| Topic | Kind | Required fields | Sent by |
|---|---|---|---|
| task.created | event | task_id, objective | orchestrator |
| task.planned | event | task_id, steps | orchestrator |
| subtask.assign | request | subtask_id, title | orchestrator → agent |
| subtask.result | result | subtask_id, ok, summary | agent → orchestrator |
| subtask.failed | error | subtask_id, error, will_retry | agent → supervisor |
| subtask.reassigned | event | subtask_id, from_agent, to_agent | supervisor → agent |
| task.finished | event | task_id, status | orchestrator |
| verify.result, agent.created, help.request, help.answer, security.alert | (see code) | | contracts defined and enforced, but **no code sends them yet** (verification results travel in the verify subtask's result) |

## Task ownership

Ownership is the **lease**: `subtasks.lease_owner` plus `lease_expires_at`. Only the owner can heartbeat, checkpoint, complete or fail a subtask (fencing in `queue.py`; `LeaseLost` otherwise). The queue is the source of truth for who works on what. Messages are the record of what was said.

## Event flow of one task

```
orchestrator ─task.created(*)─► 
planning  ◄─ (queue lease) ; planning ─subtask.result─► orchestrator
orchestrator ─task.planned(*)─► ; ─subtask.assign─► file, memory ...
file ─subtask.result─► orchestrator      (or)  file ─subtask.failed─► supervisor
supervisor ─subtask.reassigned─► coding   (when dead-lettered and another agent can do it)
orchestrator ─task.finished(*)─►
```

Agents are driven by the queue, not by polling their inbox. The inbox (`MessageBus.inbox`) is available for agents and outside tools; `sonu status <task>` shows the full thread.

## Failure and timeout handling

| Situation | Handling | Test |
|---|---|---|
| Agent raises or a tool fails | `subtask.failed`; retry with exponential backoff (2 s, 4 s … ≤ 300 s, ±25 % jitter) while attempts remain | `test_retry_backoff_then_dead_letter` |
| Step exceeds `timeout_s` | Cancel flag is set (the agent stops at its next checkpoint); recorded as a `timeout` recovery event; retry | `test_timeout_dead_letter_then_replan` |
| Worker dies | Lease expires (no heartbeat) → the sweeper retries the subtask; the session is marked `lost` after 3 missed lease periods | `test_killed_worker_resumes_from_checkpoint` |
| Worker loses its lease while running | It stops and reports nothing; the new owner's result wins | fencing in `test_idempotency_and_fencing` |
| Attempts exhausted | `dead` + `dead_letters` row → supervisor decision | same tests |
