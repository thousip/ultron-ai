# Database schema

*SQLite 3 (3.46 tested), one file: `$SONU_HOME/sonu.db` (default `~/.sonu/sonu.db`). Migrations: `core/sonu/migrations/`. Code: `core/sonu/db.py`. Tests: `MigrationTest`.*

## Why SQLite

It ships inside Python on the phone, in the cloud and in CI, costs ₹0, needs no server, and gives transactions, WAL crash safety, foreign keys, CHECK constraints, partial unique indexes and FTS5. Several processes can share it (`busy_timeout` 10 s, `BEGIN IMMEDIATE` for leases).

## Entity relationships

```
projects 1─* tasks 1─* subtasks 1─* checkpoints
   │            │          ├─* subtask_deps (subtask → depends_on subtask)
   │            │          ├─1 dead_letters
   │            │          └─* recovery_events
   │            └─* messages
   ├─* memory_records ── memory_fts (FTS5, kept in sync by triggers)
   ├─* tool_executions ──(subtask)
   ├─* automations
   ├─* strategy_outcomes
   └─* permissions (NULL project = every project)
agents 1─* agent_configs (versioned, one active) ; agents 1─* permissions
tools (registry) ; skills (versioned proposals / installed skills) ; audit_events (hash chain)
execution_sessions (workers) ; metrics ; spans ; schema_migrations
```

## Tables

| Table | Purpose | Key constraints and indexes |
|---|---|---|
| projects | isolation unit + workspace folder | name UNIQUE; status IN (active, archived) |
| agents | built-in and dynamic agents | name PK, lower-case; kind IN (builtin, dynamic) |
| agent_configs | versioned config | UNIQUE(agent, version); partial UNIQUE: one active per agent; config is valid JSON |
| permissions | least privilege | UNIQUE(agent, tool, action, project_id); index (agent, tool) |
| tasks | objectives | status CHECK; idempotency_key UNIQUE; index (project_id, status) |
| subtasks | **the persistent queue** | status CHECK; `(status='leased') = (lease_owner IS NOT NULL)`; idempotency_key UNIQUE; UNIQUE(task_id, seq); indexes for ready-work, task and lease scans |
| subtask_deps | dependency graph | PK (subtask, depends_on); no self-dependency |
| dead_letters | exhausted subtasks | UNIQUE subtask_id; requeued_at |
| messages | agent-to-agent | kind CHECK; body valid JSON; inbox index (recipient, acked_at, id) |
| execution_sessions | worker heartbeats | status IN (running, stopped, lost) |
| checkpoints | progress inside a subtask | UNIQUE(subtask_id, seq) |
| memory_records | memory | kind IN (working, short, long); UNIQUE(project, key, version); partial UNIQUE: one current per key; content ≤ 20000 |
| memory_fts | FTS5 index | content table = memory_records; insert/update/delete triggers |
| tools | tool registry | actions JSON {action: risk}; available + reason |
| tool_executions | every tool call | status CHECK; args redacted; indexes (project, time), (tool, action, status) |
| skills | improvement proposals and installed skills | status CHECK; UNIQUE(name, version); partial UNIQUE: one active per name |
| audit_events | append-only hash chain | triggers ABORT any UPDATE or DELETE; hash UNIQUE |
| recovery_events | what recovery did | kind CHECK (lease_expired, session_lost, retry_scheduled, dead_lettered, requeued, resumed_from_checkpoint, replanned, timeout) |
| metrics, spans, strategy_outcomes | observability and learning (migration 0002) | PK (name, labels); trace index; outcome CHECK |
| automations | recurring objectives (migration 0003) | every_s ≥ 60; max_runs 1..10000 |

## Transactions

- `db.tx()` = `BEGIN IMMEDIATE … COMMIT`, with ROLLBACK on any exception. Nested use joins the outer transaction.
- Every multi-row change is one transaction: lease, complete + unblock, fail + dead letter + recovery event, re-plan, memory version switch.
- Leasing selects and updates inside one IMMEDIATE transaction, so two processes can't take the same subtask.

## Migration strategy (DONE)

1. Files are named `NNNN_name.sql`; versions must be 1..n with no gaps.
2. `schema_migrations` stores the version, name, **SHA-256 checksum** and time. An applied file that changes later stops start-up (`MigrationError`). History is never rewritten: fixes go in a new migration.
3. Before migrating a database that already has migrations, an online backup copy is written next to it: `sonu.db.bak-v<N>-<time>`.
4. Each migration runs statement by statement inside its own transaction. A failure rolls the whole migration back and stops (tested: `test_failed_migration_rolls_back`).
5. Migrations are additive (new tables, columns, indexes). A destructive change would need a copy-table migration, a backup and the user's approval. None exist.
