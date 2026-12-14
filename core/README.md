# SONU Core

The background multi-agent runtime of ULTRON/SONU: objectives → plan → specialist agents → tools → **independent verification** → memory, on a persistent SQLite queue that survives crashes. Python 3.10+ standard library only (₹0, nothing to install).

```sh
sh deploy/setup.sh                                   # once: checks, creates ~/.sonu, runs the tests
./sonu.sh run "create a file notes/a.txt with hello then remember that notes exist"
./sonu.sh run "research Godavari river"              # reads Wikipedia, saves research/godavari-river.md
./sonu.sh capabilities                               # what it understands
./sonu.sh status · ./sonu.sh worker · ./sonu.sh audit · ./sonu.sh --help
```

Docs: [../docs/sonu-core/](../docs/sonu-core/) (11 documents). Progress log: [PROGRESS.md](PROGRESS.md). Tests: `python3 -m unittest discover -s tests -v`.

## Connect the ULTRON app (same phone)
```sh
sh deploy/start-api.sh --show-token   # once: paste this into ULTRON → Settings → SONU Core
sh deploy/start-api.sh                # API + worker on http://127.0.0.1:8765 (Ctrl+C or SIGTERM stops both)
```
Then say "core: <task>" / "కోర్ పని <task>", "core status", "cancel the core task", "core history" or "check core".
The app accepts only 127.0.0.1/localhost addresses and stores the token encrypted.
