# System architecture

*Describes the code on branch `overnight-autonomous-implementation` (2026-12-12). Status labels: **DONE** = built and tested, **PARTIAL**, **UNVERIFIED** = built but not tested, **NOT IMPLEMENTED**.*

## 1. The two halves

ULTRON/SONU has two parts.

| Part | Where | Language | What it does | Status |
|---|---|---|---|---|
| **ULTRON app** | `app/` | Kotlin + Compose | Android launcher and companion: wake word "Sonu", voice, character, panels, phone control through Accessibility, Gemini chat | Unchanged tonight (v0.15, phone checklist still pending) |
| **SONU Core** | `core/` | Python 3.10+, standard library only | Multi-agent runtime: objectives → plans → agents → tools → verification → memory, with a persistent queue and crash recovery | **DONE** (new tonight) |

**Why SONU Core is in Python (decision D24).** The fixed decisions ask for a background runtime with a database, migrations and crash recovery, chosen to suit the real environment.

- The app can only be built by GitHub CI. There is no Android SDK here, so on-device agent code couldn't be run or tested tonight.
- Python and SQLite (with FTS5) are already on the phone, in Termux and proot Ubuntu. They are also on every free Linux VM and on GitHub's runners.
- Using only the standard library means `pip install` is never needed. That keeps it at ₹0 and keeps the supply-chain surface at zero.

The app is left untouched, so no existing feature can break.

## 2. Deployment picture (hybrid Android + cloud)

```
 ┌──────────────────────── Android phone (OPPO, Android 16) ────────────────────────┐
 │                                                                                   │
 │  ULTRON app (Kotlin)              Termux / proot Ubuntu                           │
 │  ├ voice, wake word, UI           ┌───────────────── SONU Core ─────────────────┐ │
 │  ├ phone control (Accessibility)  │ sonu worker (background, Termux:Boot)       │ │
 │  └ (future) HTTP bridge ─────────►│ sonu serve  127.0.0.1:8765  (Bearer token)  │ │
 │        NOT IMPLEMENTED            │ ~/.sonu/sonu.db  (SQLite WAL)               │ │
 │                                   │ ~/.sonu/workspaces/<project>/               │ │
 │                                   │ android tool → `am start` (SONU_ANDROID=1)  │ │
 │                                   └─────────────────────────────────────────────┘ │
 └───────────────────────────────────────────────────────────────────────────────────┘
                    │ HTTPS (allow-listed hosts only)
                    ▼
   Wikipedia API · GitHub API · Gemini free tier (optional, needs GEMINI_API_KEY)

 ┌──────────────── Cloud (₹0) ────────────────┐
 │ GitHub Actions: core-tests.yml runs lint,   │
 │ all tests and an end-to-end CLI run         │
 │ Any free Linux VM: same code, systemd unit  │
 │ (core/deploy/sonu-worker.service)           │
 └─────────────────────────────────────────────┘
```

Runtime selection is automatic (`runtime.detect_runtime()`). It reports `android-termux`, `linux` or `cloud`, plus whether these are present: the sandbox (bubblewrap really isolating, or process limits only), Android control, and the LLM. Tools that need something missing register as **unavailable** with the reason. They never pretend.

## 3. Components

| Component | File | Responsibility |
|---|---|---|
| Storage | `sonu/db.py`, `sonu/migrations/*.sql` | SQLite connection (WAL, foreign keys, busy timeout), checksummed migrations, backup before migrating, explicit transactions |
| Runtime | `sonu/runtime.py` | Wires everything; projects; runtime detection; config (`~/.sonu/config.json`) |
| Orchestrator | `sonu/orchestrator.py` | The state machine for every objective, plus the supervisor's decisions (reassign / re-plan / fail) |
| Planner | `sonu/planner.py` | Understanding (intent per part of the objective), deterministic templates, optional LLM planner, plan validator |
| Agents | `sonu/agents/` | 12 built-in specialists, dynamic agents, registry |
| Tools | `sonu/tools/` | 11 adapters behind one checked call path |
| Queue | `sonu/queue.py` | Leases, heartbeats, retries with backoff, idempotency, dead letters, checkpoints |
| Worker | `sonu/worker.py` | Background loop, time limits, crash recovery sweep, automations |
| Memory | `sonu/memory.py` | Project-scoped, versioned, full-text memory |
| Messaging | `sonu/messaging.py` | Durable agent-to-agent messages with contracts |
| Verification | `sonu/verify.py` | Independent re-observation of outcomes |
| Security | `sonu/security.py` | Secrets, redaction, validation, untrusted content, permissions, hash-chained audit |
| Learning | `sonu/learning.py`, `sonu/skills.py` | Lessons, failure analysis, gated improvement proposals, installable skills |
| Observability | `sonu/observability.py` | JSON logs, metrics (Prometheus text), trace spans |
| Interfaces | `sonu/__main__.py`, `sonu/api.py`, `sonu.sh` | CLI and HTTP API |

## 4. Main data flow

```
user / API / automation
   │  objective text
   ▼
Orchestrator.submit ──► tasks row + plan subtask (queue) + "task.created" event + audit
   ▼
Worker leases plan subtask ──► PlanningAgent ──► Planner (templates | skill | LLM) ──► validated plan
   ▼
Orchestrator.advance ──► one subtask per step (dependencies, idempotency keys) + "subtask.assign" messages
   ▼
Workers lease ready steps ──► Agent.perform ──► ToolRegistry.invoke (permission → validate → run → record)
   │                              │ checkpoint after every action; heartbeat while running
   │ failure → retry with backoff → dead letter → supervisor: reassign / re-plan / fail
   ▼
all steps succeeded ──► verify subtask (TestingAgent re-observes with its own tools)
   ▼
passed → task succeeded (result + verification level) │ failed → re-plan once → else task failed
   ▼
learn subtask (MemoryAgent) ──► strategy_outcomes rows + lesson / failure memory
```

## 5. Boundaries

- **Android ↔ Core:** the app does not call SONU Core yet. The HTTP API is built and tested, but the Kotlin client is **NOT IMPLEMENTED**. On the phone, Core reaches Android only through Termux's `am` (open URL or app) and `termux-notification`, and only when `SONU_ANDROID=1`. Banking and payment packages are refused, matching ULTRON's safety rules.
- **Core ↔ cloud:** outbound HTTPS only, to allow-listed hosts. No inbound exposure: the API binds to 127.0.0.1 by default.
- **Project ↔ project:** every table row carries `project_id`, and every query filters on it. File, shell, git and database tools are confined to the project's workspace.
