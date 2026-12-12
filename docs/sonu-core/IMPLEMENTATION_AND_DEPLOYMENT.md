# Implementation and deployment

*Branch: `overnight-autonomous-implementation`. Code: `core/` (≈ 5,300 lines including tests and SQL; Python standard library only).*

## Implementation status

| Area | Status | Evidence |
|---|---|---|
| SQLite schema, 3 migrations, checksums, backups | DONE | `MigrationTest` |
| Persistent queue: leases, heartbeats, retries, idempotency, dead letters, checkpoints | DONE | `QueueTest`, crash test |
| Orchestrator, full cycle | DONE | `EndToEndTest` |
| 12 specialist agents + dynamic agents | DONE (dynamic creation by user/CLI only: PARTIAL) | `AgentsTest` |
| Agent messaging with contracts | DONE | `test_message_contracts` |
| Independent verification | DONE (Android: "reported" level only) | lying-tool test |
| Supervisor: reassign, re-plan, fail | DONE | reassignment and timeout tests |
| Crash recovery across processes | DONE | SIGKILL test |
| Project memory: versions, FTS, isolation | DONE | `MemoryTest` |
| Security: permissions, secrets, redaction, audit chain, injection handling | DONE | `SecurityTest`, `ToolTest` |
| Shell sandbox | DONE in CI (bubblewrap); PARTIAL on the phone (process limits) | `test_shell_controls` |
| Tools: files, shell, git, database, memory, guard, http, automation | DONE | `ToolTest` |
| Browser | PARTIAL (text only, no JavaScript) | live test |
| Android tool | UNVERIFIED on the phone | unavailable path tested |
| LLM planner and tool (Gemini) | UNVERIFIED (no key here) | unavailable path tested |
| Self-improvement and skills | DONE | `SelfImprovementTest` |
| CLI, HTTP API | DONE | `ApiTest`, manual CLI runs |
| Background worker | DONE on Linux; Termux:Boot UNVERIFIED | background CLI run |
| ULTRON app ↔ SONU Core bridge (Kotlin client) | NOT IMPLEMENTED | — |
| Telugu objectives in the Core planner | NOT IMPLEMENTED (English templates; research supports `te` Wikipedia) | — |

## Requirements

Python ≥ 3.10 with SQLite FTS5 (Termux, Ubuntu and GitHub runners all have it). Optional: `git` (git tool), `termux-api` (notifications), `GEMINI_API_KEY` (LLM). Nothing to `pip install`.

## Environment setup

```sh
cd ~/ultron/core
sh deploy/setup.sh            # checks Python/FTS5, creates ~/.sonu and the "default" project, runs the tests
cp .env.example ~/.sonu/env   # optional; fill values yourself, never commit them
./sonu.sh secret set GEMINI_API_KEY   # optional; stored in ~/.sonu/secrets.env with mode 600
```

Config file (optional) `~/.sonu/config.json`, for example:
`{"shell_allow": ["python3","ls","cat"], "http_allow": ["en.wikipedia.org"], "llm_planner": false}`

## Run

```sh
./sonu.sh run "create a file notes/todo.txt with buy milk then remember that todo exists"
./sonu.sh run "research Godavari river"
./sonu.sh run "every 1 hours, run a security check"
./sonu.sh capabilities      # the objectives the planner understands
./sonu.sh status            # tasks, queue, workers
./sonu.sh worker            # background worker (Ctrl+C stops it gracefully)
SONU_API_TOKEN=... ./sonu.sh serve --with-worker     # HTTP API on 127.0.0.1:8765
```

## Deploy

| Target | How | Verified |
|---|---|---|
| Phone (Termux) | `deploy/termux-boot-sonu.sh` → `~/.termux/boot/`; Termux battery "unrestricted"; `SONU_ANDROID=1` only if you want it to open apps | NO |
| Phone (proot Ubuntu) | same commands, started by hand or from a Termux:Boot script that enters proot | commands verified here; boot NO |
| Free Linux VM | copy the repo to `/opt/ultron`, user `sonu`, `deploy/sonu-worker.service` | NO |
| GitHub Actions | `core-tests.yml` (automatic on push to `core/**`) | see the report |

## Build and test commands

```sh
cd core
python3 -m unittest discover -s tests -v                  # 54 tests (51 run on the phone offline)
SONU_TEST_NETWORK=1 python3 -m unittest discover -s tests # include live network tests
python3 -m pyflakes sonu tests                            # lint (pip install pyflakes)
```

The Android app build is unchanged: `.github/workflows/build.yml` (push to main).

## Roadmap and blockers

1. **Kotlin bridge:** the ULTRON app sends "Sonu, research X" to `POST /v1/objectives` (Termux on the same phone, token stored encrypted like the Gemini key) and speaks the verified result. Needs a CI build and a phone test.
2. Telugu understanding in the Core planner (reuse the app's `CommandRouter` phrase lists).
3. LLM planner test with a real Gemini key (user action: `sonu secret set GEMINI_API_KEY`, then `llm_planner: true`).
4. Phone test of Termux:Boot persistence and of the android tool.
5. Stronger sandbox on cloud VMs (verify bubblewrap there; maybe a separate user).
6. API rate limiting; scheduled `memory.prune`; semantic search (optional, offline embeddings).

**Blockers:** no Android SDK or phone automation here (bridge, android tool and boot can't be tested tonight); no Gemini key here (by design: secrets are never shared with this session).
