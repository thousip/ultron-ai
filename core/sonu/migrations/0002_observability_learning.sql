-- SONU Core schema, version 2: metrics, trace spans and what the system learns from outcomes.

CREATE TABLE metrics (
    name        TEXT NOT NULL,
    labels      TEXT NOT NULL DEFAULT '',             -- canonical "k=v,k=v" text, sorted by key
    kind        TEXT NOT NULL CHECK (kind IN ('counter', 'gauge')),
    value       REAL NOT NULL,
    updated_at  REAL NOT NULL,
    PRIMARY KEY (name, labels)
);

CREATE TABLE spans (
    id          TEXT PRIMARY KEY,
    trace_id    TEXT NOT NULL,
    parent_id   TEXT,
    name        TEXT NOT NULL,
    attrs_json  TEXT NOT NULL CHECK (json_valid(attrs_json)),
    status      TEXT NOT NULL CHECK (status IN ('ok', 'error')),
    started_at  REAL NOT NULL,
    duration_ms INTEGER NOT NULL
);
CREATE INDEX spans_trace ON spans(trace_id, started_at);

-- One row per finished step, so the system can see which strategy works for which kind of objective.
CREATE TABLE strategy_outcomes (
    id          INTEGER PRIMARY KEY,
    project_id  TEXT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    intent      TEXT NOT NULL,
    strategy    TEXT NOT NULL,                         -- plan template or skill name@version
    agent       TEXT NOT NULL,
    tool        TEXT,
    outcome     TEXT NOT NULL CHECK (outcome IN ('success', 'failure')),
    error_class TEXT,
    created_at  REAL NOT NULL
);
CREATE INDEX strategy_lookup ON strategy_outcomes(intent, strategy, outcome);
CREATE INDEX strategy_failures ON strategy_outcomes(agent, tool, error_class) WHERE outcome = 'failure';
