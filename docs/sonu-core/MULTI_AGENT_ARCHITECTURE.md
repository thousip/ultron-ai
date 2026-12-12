# Multi-agent architecture

*Code: `core/sonu/orchestrator.py`, `core/sonu/agents/`. Tests: `tests/test_orchestration.py`.*

## Orchestrator (DONE)

The orchestrator is stateless code over persistent state. `Orchestrator.advance(task_id)` reads the task's subtasks and takes the next step. It is idempotent: every subtask it creates has a deterministic key such as `<task>:<plan_no>:step:<id>`. So any worker can call it again after any crash.

| Stage | How |
|---|---|
| OBJECTIVE | `submit()` validates the text (≤ 4000 chars, control characters removed). Optional idempotency key. Writes the `tasks` row, a plan subtask, a `task.created` event and an audit entry |
| UNDERSTAND | `planner.understand()` splits "A then B" (never inside quotes) and names an intent for each part. Stored in `tasks.intent_json` |
| PLAN | `PlanningAgent` → `Planner.plan()`: templates, then active installed skills, then the LLM (only if switched on) |
| DELEGATE | `_materialize()`: one subtask per step, in topological order, dependencies mapped, `subtask.assign` message to the agent |
| EXECUTE / OBSERVE | Workers lease ready subtasks. Agents call tools; results and evidence are stored |
| VERIFY | When every step succeeded: a `verify` subtask for the Testing agent, which re-observes the checks |
| LEARN | After completion: a `learn` subtask for the Memory agent |
| COMPLETE | `_finish()`: status, result (including the verification level), events, metrics, audit |

**A tool's "ok" is never success.** Test `test_tool_success_is_not_trusted_without_verification` swaps in a file tool that claims success without writing. The task fails at verification, re-plans once, and is reported as failed.

## Supervisor decisions (DONE)

When a step is dead-lettered, the supervisor logic in `_handle_dead` decides what happens.

1. **Reassign** when the error is not a refusal or bad input. It looks for another agent that holds *every* permission the step needs (`AgentRegistry.capable`), excluding agents that already tried. Then it creates a new subtask, points waiting dependents at it, and sends `subtask.reassigned`. Tested: `test_failed_step_is_reassigned_to_another_capable_agent` (file agent fails → coding agent succeeds).
2. **Re-plan** once (`MAX_REPLANS = 1`), with the failure reason passed to the planner. Tested: `test_timeout_dead_letter_then_replan`.
3. **Fail** the task. A security refusal (`denied`) fails immediately with no re-plan, because re-planning around a rule would be trying to get past it. Tested: `test_refused_action_fails_without_workaround`.

## Specialist agents (DONE: 12 built in)

| Agent | Responsibility | Inputs → outputs | Permissions (tool.action) |
|---|---|---|---|
| planning | objective → validated plan | objective, memory context → plan | memory.search/recall, llm.generate |
| research | search and read sources, extractive summary | topic → summary, report, sources, injection flags (**untrusted**) | browser.*, http.get, memory.search |
| coding | write code and tests, run them, commit | file specs/commands → files with hashes, exit codes, commit id | files read/write, git.*, shell.run, llm.generate |
| browser | read allow-listed pages | url → title, text, links (untrusted) | browser.*, http.get |
| android | open URL or app, notify | url/package → `am` output (**reported only**) | android.* |
| file | workspace files, never delete | paths/content → sha256 evidence | files.* |
| database | the project's own SQLite | SQL with parameters → rows / changed | database.* |
| automation | recurring objectives | objective, interval → automation id | automation.* |
| security | audit chain, secret scan, injection scan | → findings | guard.*, files read |
| testing | run tests; **verify outcomes** | checks → pass/fail per check | read-only files, shell.run, db query, git log/status, memory recall, automation.list, http.get, guard checks |
| memory | store and retrieve; record lessons | key/content, finished task → versions | memory.* |
| supervisor | reassign / re-plan / judge | task state → decisions | memory read, guard.permissions, files.stat/exists |

Specialised behaviour lives in `agents/specialists.py`: `ResearchAgent` checkpoints after the search and after each page, `PlanningAgent`, `TestingAgent` (verify mode) and `MemoryAgent` (learn mode). The others use the generic `Agent.perform`, which runs the step's action list and saves a checkpoint after every action.

Data passes between steps with `{"$from": "<step>", "path": "field"}` arguments. These are resolved at run time from the successful result of the same task's step (`agents/base.resolve_refs`).

## Dynamic agents (DONE)

`AgentRegistry.create_dynamic(name, role, description, permissions, based_on, requested_by)` (CLI: `sonu agent-create`):

- The new agent gets a **subset** of an existing agent's permissions. Asking for more raises `PermissionDenied` and is audited.
- Its row goes in `agents` (kind `dynamic`) with a versioned `agent_configs` entry. `load_dynamic()` rebuilds it after a restart (tested).
- It runs with the base agent's Python class.

Limit: today the planner doesn't create dynamic agents by itself. Creation is a user, CLI or API action. **PARTIAL** with respect to "agents create agents".

## Agent lifecycle

`registered (agents + agent_configs v1)` → `enabled` → used by plan steps → configuration changes create a new active version (the unique index allows one active config) → can be disabled (`agents.enabled = 0`; `AgentRegistry.get` then refuses it).
