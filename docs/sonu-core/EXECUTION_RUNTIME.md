# Execution runtime

*Code: `core/sonu/runtime.py`, `worker.py`, `tools/shell.py`.*

## Runtime selection (DONE)

`detect_runtime()` picks the runtime kind and reports its capabilities.

| Kind | Detected by | Capabilities |
|---|---|---|
| `android-termux` | `TERMUX_VERSION`, `/data/data/com.termux`, or the `am` command | android tool if `SONU_ANDROID=1`; sandbox = process limits (bubblewrap does **not** isolate under proot, measured tonight) |
| `cloud` | `GITHUB_ACTIONS`, `CODESPACES`, `SONU_CLOUD` | no android tool; bubblewrap used only if its self-test proves isolation |
| `linux` | otherwise | same as cloud |

Per tool, `Tool.available()` decides at registration. The `tools` table records `available` and `unavailable_reason` (`sonu tools`).

## Local execution (DONE)

- `./sonu.sh run "<objective>"` submits, runs an in-process worker until the task ends, and prints the verified result. Exit code 0 only on success.
- Tool calls run in a thread with a deadline (`ToolRegistry.invoke`, 60 s default). Programs get their own limits.

**Shell sandbox (`tools/shell.py`):**

- an argv list, never a shell
- an allowlist (`shell_allow` in config; the default includes `python3`, `ls`, `cat`, `grep` …)
- no arguments that point outside the workspace or use `..`
- environment cleared (secrets are not inherited, tested)
- `RLIMIT_CPU`, `RLIMIT_AS` (1 GB), `RLIMIT_FSIZE` (50 MB), `RLIMIT_NPROC`
- wall-clock timeout ≤ 600 s and output caps

**Honest limit:** `python3` is on the default allowlist, so code run by the coding and testing agents can do anything the user account can. This is a process-level sandbox, not a container, unless bubblewrap's self-test passes (`bwrap_isolates()`). **PARTIAL.**

## Cloud execution (DONE for CI; UNVERIFIED for a VM)

- `.github/workflows/core-tests.yml` runs lint, all tests (including live network tests) and an end-to-end CLI run on every push that touches `core/`. It needs no secrets.
- `core/deploy/sonu-worker.service` is a systemd unit (hardened: `NoNewPrivileges`, `ProtectSystem=strict`) for any free VM. **UNVERIFIED:** no VM was available tonight.

## Task scheduling (DONE)

- Priority (0 = most urgent), then age, then sequence (`queue.lease`).
- Dependencies: a subtask stays `blocked` until all of its dependencies succeed (`_unblock`).
- Recurring objectives: the `automations` table (migration 0003). The worker's sweep submits due ones with the idempotency key `auto:<id>:<run>`, so two workers can't both start the same run (compare-and-set on `runs`). At most 20 per project; at most once a minute.
- Workers can be limited to certain agents: `Worker(agents=[...])`.

## Long-running background jobs (DONE; PARTIAL on Android)

- `./sonu.sh worker` runs until SIGTERM or SIGINT (graceful: the current subtask finishes). It heartbeats its session and sweeps every 5 s (lost sessions, expired leases, stalled tasks, due automations).
- Several worker processes can share one database: leases use `BEGIN IMMEDIATE` transactions.
- Phone: `core/deploy/termux-boot-sonu.sh` (Termux:Boot plus wake-lock). Android/ColorOS may still kill background processes. Crash recovery covers that, but work pauses until the worker starts again. **Not tested on the phone across a reboot.**
