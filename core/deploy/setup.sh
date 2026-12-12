#!/bin/sh
# One-time setup for SONU Core on the phone (Termux / proot Ubuntu) or any Linux machine. No extra packages needed.
set -e
cd "$(dirname "$0")/.."
python3 -c 'import sys, sqlite3; assert sys.version_info >= (3, 10), "Python 3.10+ needed"; sqlite3.connect(":memory:").execute("create virtual table t using fts5(x)")' \
  || { echo "Need Python 3.10+ with SQLite FTS5"; exit 1; }
./sonu.sh init --project "${1:-default}"
echo "Running tests (about 2 minutes)..."
python3 -m unittest discover -s tests -q
echo "Done. Try: ./sonu.sh run \"remember that setup worked\""
