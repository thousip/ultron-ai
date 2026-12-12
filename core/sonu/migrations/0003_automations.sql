-- SONU Core schema, version 3: recurring objectives, run by the background worker.

CREATE TABLE automations (
    id           TEXT PRIMARY KEY,
    project_id   TEXT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    objective    TEXT NOT NULL CHECK (length(objective) BETWEEN 1 AND 4000),
    every_s      REAL NOT NULL CHECK (every_s >= 60),
    next_run_at  REAL NOT NULL,
    max_runs     INTEGER NOT NULL DEFAULT 100 CHECK (max_runs BETWEEN 1 AND 10000),
    runs         INTEGER NOT NULL DEFAULT 0,
    enabled      INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0, 1)),
    created_by   TEXT NOT NULL,
    last_task_id TEXT REFERENCES tasks(id) ON DELETE SET NULL,
    created_at   REAL NOT NULL
);
CREATE INDEX automations_due ON automations(enabled, next_run_at);
