"""SQLite storage: connection settings, schema migrations with backups, and transactions."""
from __future__ import annotations

import contextlib
import hashlib
import os
import re
import sqlite3
import time
from pathlib import Path

MIGRATIONS_DIR = Path(__file__).with_name("migrations")
_MIGRATION_NAME = re.compile(r"^(\d{4})_([a-z0-9_]+)\.sql$")


class MigrationError(RuntimeError):
    pass


def connect(path: str | os.PathLike) -> sqlite3.Connection:
    """Opens the database with the settings every SONU process uses.

    - WAL journal: readers don't block the writer, and a crash never leaves a half-written page.
    - foreign_keys ON: the schema's references are enforced.
    - busy_timeout: several worker processes may share one database file.
    - isolation_level None: transactions are explicit (see `tx`).
    """
    path = str(path)
    if path != ":memory:":
        Path(path).parent.mkdir(parents=True, exist_ok=True)
    conn = sqlite3.connect(path, timeout=10, isolation_level=None, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys = ON")
    conn.execute("PRAGMA busy_timeout = 10000")
    if path != ":memory:":
        conn.execute("PRAGMA journal_mode = WAL")
        conn.execute("PRAGMA synchronous = NORMAL")
    return conn


@contextlib.contextmanager
def tx(conn: sqlite3.Connection, immediate: bool = True):
    """One transaction. IMMEDIATE takes the write lock at the start, so two workers can't lease the same row."""
    if conn.in_transaction:  # nested use joins the outer transaction
        yield conn
        return
    conn.execute("BEGIN IMMEDIATE" if immediate else "BEGIN")
    try:
        yield conn
    except BaseException:
        conn.execute("ROLLBACK")
        raise
    else:
        conn.execute("COMMIT")


def available_migrations() -> list[tuple[int, str, str, str]]:
    """(version, name, sql, sha256) for every file in migrations/, in order."""
    out = []
    for f in sorted(MIGRATIONS_DIR.iterdir()):
        m = _MIGRATION_NAME.match(f.name)
        if not m:
            continue
        sql = f.read_text(encoding="utf-8")
        out.append((int(m.group(1)), m.group(2), sql, hashlib.sha256(sql.encode()).hexdigest()))
    versions = [v for v, *_ in out]
    if versions != list(range(1, len(versions) + 1)):
        raise MigrationError(f"migration versions must be 1..n without gaps, found {versions}")
    return out


def applied_migrations(conn: sqlite3.Connection) -> dict[int, str]:
    conn.execute(
        "CREATE TABLE IF NOT EXISTS schema_migrations (version INTEGER PRIMARY KEY, name TEXT NOT NULL, "
        "checksum TEXT NOT NULL, applied_at REAL NOT NULL)"
    )
    return {r["version"]: r["checksum"] for r in conn.execute("SELECT version, checksum FROM schema_migrations")}


def backup(conn: sqlite3.Connection, db_path: str, label: str) -> str | None:
    """Copies the live database with SQLite's online backup API. Returns the backup path."""
    if db_path == ":memory:":
        return None
    dest = f"{db_path}.bak-{label}-{int(time.time())}"
    target = sqlite3.connect(dest)
    try:
        conn.backup(target)
    finally:
        target.close()
    return dest


def migrate(conn: sqlite3.Connection, db_path: str = ":memory:") -> list[int]:
    """Applies pending migrations, each in its own transaction. Returns the versions applied.

    - An applied migration whose file has changed stops everything (checksum mismatch): history is never rewritten.
    - Before changing a database that already holds data, a backup copy is made next to it.
    - A failing migration is rolled back completely and raised; later migrations are not attempted.
    """
    done = applied_migrations(conn)
    pending = []
    for version, name, sql, checksum in available_migrations():
        if version in done:
            if done[version] != checksum:
                raise MigrationError(f"migration {version:04d}_{name} was changed after it was applied")
            continue
        pending.append((version, name, sql, checksum))
    if not pending:
        return []
    if done:
        backup(conn, db_path, f"v{max(done)}")
    applied = []
    for version, name, sql, checksum in pending:
        try:
            # executescript() commits first, so the statements run one by one inside our own transaction.
            conn.execute("BEGIN IMMEDIATE")
            for stmt in split_sql(sql):
                conn.execute(stmt)
            conn.execute(
                "INSERT INTO schema_migrations(version, name, checksum, applied_at) VALUES (?,?,?,?)",
                (version, name, checksum, time.time()),
            )
            conn.execute("COMMIT")
        except Exception as e:
            if conn.in_transaction:
                conn.execute("ROLLBACK")
            raise MigrationError(f"migration {version:04d}_{name} failed and was rolled back: {e}") from e
        applied.append(version)
    return applied


def split_sql(sql: str) -> list[str]:
    """Splits a migration file into statements. Knows about comments, quotes and trigger bodies (BEGIN ... END;)."""
    lines = [ln for ln in sql.splitlines() if not ln.strip().startswith("--")]
    text = "\n".join(lines)
    stmts, buf = [], ""
    for chunk in text.split(";"):
        buf += chunk + ";"
        if sqlite3.complete_statement(buf):
            if buf.strip(" \n;"):
                stmts.append(buf.strip())
            buf = ""
    if buf.strip(" \n;"):
        raise MigrationError(f"incomplete SQL statement at end of migration: {buf[:80]!r}")
    return stmts


def open_db(path: str | os.PathLike) -> sqlite3.Connection:
    conn = connect(path)
    migrate(conn, str(path))
    return conn
