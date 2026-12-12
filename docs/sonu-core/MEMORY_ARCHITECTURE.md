# Memory architecture

*Code: `core/sonu/memory.py`, `tools/data.py` (MemoryTool), `learning.py`. Tests: `MemoryTest`.*

## Kinds (DONE)

| Kind | Lifetime | Used for |
|---|---|---|
| working | until its task ends (`end_task` expires it) | scratch state of one task (`task_id` set) |
| short | 7 days by default (`SHORT_TTL_S`) | research findings, outcomes, failures, recent facts |
| long | no expiry | user facts ("remember that …"), lessons from successful tasks |

Agents' in-flight state is **checkpointed** in the queue (`checkpoints`), not in memory. Memory is for knowledge.

## Project isolation (DONE, tested)

Every `MemoryStore` method takes `project_id`, and every SQL statement filters on it, including full-text search, where the FTS match is joined back to `memory_records` and filtered by project. The `MemoryTool` takes `project_id` from the **context, never from arguments**, so an agent can't ask for another project's memory. Test `test_isolation_between_projects` checks recall, search and context building across two projects.

## Writing and versioning (DONE)

- `remember(project, key, content, kind, source, trusted, tags, task_id, ttl)`:
  - same content → only the expiry is refreshed
  - different content → the old row gets `current = 0` and a new row with `version + 1` is inserted, in one transaction (a partial unique index allows one current row per key)
- `history()` lists all versions. `rollback(version)` makes an old version current again **as a new version**. `forget()` is a soft delete (expires now; history kept).
- Content passes through the redactor first, so secrets never reach memory (tested).
- Who writes what: only the memory and supervisor agents may write `long` memory or mark memory as trusted. Research findings are stored with `trusted = 0`.

## Retrieval and context (DONE)

- `search()`: FTS5 `MATCH` on the query's words, ranked by `bm25`, current and unexpired rows only, optional kind filter, optional exclusion of untrusted rows.
- `context(project, objective, budget_chars=4000)`: best matches first, then recent long-term memories, cut to the budget. **Untrusted memories are wrapped** in `<<<UNTRUSTED CONTENT …>>>` markers (tested). This is what the planner, including the LLM planner, receives.
- `recent(kind)`, `working(task)`, `recall(key)`.

## Learning writes (DONE)

After each task the Memory agent's `learn` step (`Learning.learn_from_task`) writes:

- `lesson:<intent>` (long, on success) or `failure:<intent>` (short, on failure)
- `outcome:<task>`
- one `strategy_outcomes` row per step

It is idempotent: a retried learn step does nothing.

## Maintenance and recovery

- `prune()` physically deletes expired short-term and working rows older than 30 days. Long-term memory is never pruned. (No scheduler calls `prune` yet: run it by hand. **PARTIAL.**)
- Memory is in the same SQLite file, so it shares WAL crash safety and the backups made before migrations. A full backup is simply a copy of `sonu.db` while no worker is writing, or SQLite's `.backup`.
- Not implemented: semantic (embedding) search. FTS5 keyword search is used: ₹0 and offline.
