-- SONU Core schema, version 1.
-- Every table that holds project data has a NOT NULL project_id. Queries in the code always filter by it,
-- so one project can never read another project's memory, tasks or files.

CREATE TABLE projects (
    id           TEXT PRIMARY KEY,
    name         TEXT NOT NULL UNIQUE CHECK (length(name) BETWEEN 1 AND 80),
    workspace    TEXT NOT NULL,                       -- folder the file/shell/git tools are confined to
    status       TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'archived')),
    created_at   REAL NOT NULL
);

CREATE TABLE agents (
    name         TEXT PRIMARY KEY CHECK (name GLOB '[a-z]*' AND length(name) <= 40),
    kind         TEXT NOT NULL CHECK (kind IN ('builtin', 'dynamic')),
    role         TEXT NOT NULL,
    description  TEXT NOT NULL,
    created_by   TEXT NOT NULL,                       -- 'system' or the agent that created it
    enabled      INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0, 1)),
    created_at   REAL NOT NULL
);

CREATE TABLE agent_configs (
    id           INTEGER PRIMARY KEY,
    agent        TEXT NOT NULL REFERENCES agents(name) ON DELETE CASCADE,
    version      INTEGER NOT NULL CHECK (version >= 1),
    config_json  TEXT NOT NULL CHECK (json_valid(config_json)),
    active       INTEGER NOT NULL DEFAULT 0 CHECK (active IN (0, 1)),
    created_at   REAL NOT NULL,
    UNIQUE (agent, version)
);
CREATE UNIQUE INDEX one_active_config ON agent_configs(agent) WHERE active = 1;

CREATE TABLE permissions (
    id           INTEGER PRIMARY KEY,
    agent        TEXT NOT NULL REFERENCES agents(name) ON DELETE CASCADE,
    tool         TEXT NOT NULL,
    action       TEXT NOT NULL,                       -- tool action, or '*' for every action of the tool
    project_id   TEXT REFERENCES projects(id) ON DELETE CASCADE,  -- NULL = every project
    granted_by   TEXT NOT NULL,
    created_at   REAL NOT NULL,
    UNIQUE (agent, tool, action, project_id)
);
CREATE INDEX permissions_lookup ON permissions(agent, tool);

-- An objective given by the user. Its work is split into subtasks.
CREATE TABLE tasks (
    id              TEXT PRIMARY KEY,
    project_id      TEXT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    objective       TEXT NOT NULL CHECK (length(objective) BETWEEN 1 AND 4000),
    intent_json     TEXT CHECK (intent_json IS NULL OR json_valid(intent_json)),
    status          TEXT NOT NULL DEFAULT 'planning'
                    CHECK (status IN ('planning', 'running', 'verifying', 'succeeded', 'failed', 'cancelled')),
    idempotency_key TEXT UNIQUE,
    result_json     TEXT CHECK (result_json IS NULL OR json_valid(result_json)),
    error           TEXT,
    replans         INTEGER NOT NULL DEFAULT 0,
    created_at      REAL NOT NULL,
    updated_at      REAL NOT NULL,
    finished_at     REAL
);
CREATE INDEX tasks_project_status ON tasks(project_id, status);

-- One unit of queued work for one agent. This is the persistent queue.
CREATE TABLE subtasks (
    id               TEXT PRIMARY KEY,
    task_id          TEXT NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
    project_id       TEXT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    seq              INTEGER NOT NULL,
    kind             TEXT NOT NULL CHECK (kind IN ('plan', 'step', 'verify', 'learn')),
    agent            TEXT NOT NULL REFERENCES agents(name),
    title            TEXT NOT NULL,
    input_json       TEXT NOT NULL CHECK (json_valid(input_json)),
    status           TEXT NOT NULL DEFAULT 'queued'
                     CHECK (status IN ('blocked', 'queued', 'leased', 'succeeded', 'failed', 'dead', 'cancelled')),
    priority         INTEGER NOT NULL DEFAULT 5 CHECK (priority BETWEEN 0 AND 9),
    attempts         INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    max_attempts     INTEGER NOT NULL DEFAULT 3 CHECK (max_attempts BETWEEN 1 AND 10),
    timeout_s        REAL NOT NULL DEFAULT 120 CHECK (timeout_s > 0),
    idempotency_key  TEXT NOT NULL UNIQUE,
    not_before       REAL NOT NULL DEFAULT 0,          -- retry backoff: not leased before this time
    lease_owner      TEXT,
    lease_expires_at REAL,
    heartbeat_at     REAL,
    result_json      TEXT CHECK (result_json IS NULL OR json_valid(result_json)),
    error            TEXT,
    created_at       REAL NOT NULL,
    updated_at       REAL NOT NULL,
    finished_at      REAL,
    CHECK ((status = 'leased') = (lease_owner IS NOT NULL)),
    UNIQUE (task_id, seq)
);
CREATE INDEX subtasks_ready ON subtasks(status, not_before, priority);
CREATE INDEX subtasks_task ON subtasks(task_id, seq);
CREATE INDEX subtasks_lease ON subtasks(status, lease_expires_at);

CREATE TABLE subtask_deps (
    subtask_id    TEXT NOT NULL REFERENCES subtasks(id) ON DELETE CASCADE,
    depends_on    TEXT NOT NULL REFERENCES subtasks(id) ON DELETE CASCADE,
    PRIMARY KEY (subtask_id, depends_on),
    CHECK (subtask_id <> depends_on)
);
CREATE INDEX subtask_deps_rev ON subtask_deps(depends_on);

CREATE TABLE dead_letters (
    id          INTEGER PRIMARY KEY,
    subtask_id  TEXT NOT NULL UNIQUE REFERENCES subtasks(id) ON DELETE CASCADE,
    reason      TEXT NOT NULL,
    attempts    INTEGER NOT NULL,
    created_at  REAL NOT NULL,
    requeued_at REAL
);

-- Agent-to-agent messages (also the event log of a task).
CREATE TABLE messages (
    id             INTEGER PRIMARY KEY,
    project_id     TEXT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    task_id        TEXT REFERENCES tasks(id) ON DELETE CASCADE,
    sender         TEXT NOT NULL,
    recipient      TEXT NOT NULL,                       -- agent name, or '*' for a broadcast event
    kind           TEXT NOT NULL CHECK (kind IN ('request', 'result', 'event', 'error')),
    topic          TEXT NOT NULL,
    correlation_id TEXT,
    body_json      TEXT NOT NULL CHECK (json_valid(body_json)),
    trusted        INTEGER NOT NULL CHECK (trusted IN (0, 1)),   -- 0 = contains outside content
    created_at     REAL NOT NULL,
    acked_at       REAL
);
CREATE INDEX messages_inbox ON messages(recipient, acked_at, id);
CREATE INDEX messages_task ON messages(task_id, id);

CREATE TABLE execution_sessions (
    id           TEXT PRIMARY KEY,
    pid          INTEGER NOT NULL,
    host         TEXT NOT NULL,
    runtime      TEXT NOT NULL,
    started_at   REAL NOT NULL,
    heartbeat_at REAL NOT NULL,
    ended_at     REAL,
    status       TEXT NOT NULL CHECK (status IN ('running', 'stopped', 'lost'))
);
CREATE INDEX sessions_status ON execution_sessions(status, heartbeat_at);

CREATE TABLE checkpoints (
    id          INTEGER PRIMARY KEY,
    subtask_id  TEXT NOT NULL REFERENCES subtasks(id) ON DELETE CASCADE,
    seq         INTEGER NOT NULL,
    state_json  TEXT NOT NULL CHECK (json_valid(state_json)),
    created_at  REAL NOT NULL,
    UNIQUE (subtask_id, seq)
);

CREATE TABLE memory_records (
    id            INTEGER PRIMARY KEY,
    project_id    TEXT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    kind          TEXT NOT NULL CHECK (kind IN ('working', 'short', 'long')),
    key           TEXT NOT NULL CHECK (length(key) BETWEEN 1 AND 200),
    content       TEXT NOT NULL CHECK (length(content) <= 20000),
    tags          TEXT NOT NULL DEFAULT '',
    source        TEXT NOT NULL,                        -- agent or 'user'
    trusted       INTEGER NOT NULL CHECK (trusted IN (0, 1)),
    version       INTEGER NOT NULL DEFAULT 1 CHECK (version >= 1),
    current       INTEGER NOT NULL DEFAULT 1 CHECK (current IN (0, 1)),
    task_id       TEXT REFERENCES tasks(id) ON DELETE SET NULL,
    expires_at    REAL,
    created_at    REAL NOT NULL,
    UNIQUE (project_id, key, version)
);
CREATE UNIQUE INDEX memory_one_current ON memory_records(project_id, key) WHERE current = 1;
CREATE INDEX memory_project_kind ON memory_records(project_id, kind, current);

CREATE VIRTUAL TABLE memory_fts USING fts5(content, key, tags, content='memory_records', content_rowid='id');
CREATE TRIGGER memory_ai AFTER INSERT ON memory_records BEGIN
    INSERT INTO memory_fts(rowid, content, key, tags) VALUES (new.id, new.content, new.key, new.tags);
END;
CREATE TRIGGER memory_ad AFTER DELETE ON memory_records BEGIN
    INSERT INTO memory_fts(memory_fts, rowid, content, key, tags) VALUES ('delete', old.id, old.content, old.key, old.tags);
END;
CREATE TRIGGER memory_au AFTER UPDATE OF content, key, tags ON memory_records BEGIN
    INSERT INTO memory_fts(memory_fts, rowid, content, key, tags) VALUES ('delete', old.id, old.content, old.key, old.tags);
    INSERT INTO memory_fts(rowid, content, key, tags) VALUES (new.id, new.content, new.key, new.tags);
END;

CREATE TABLE tools (
    name          TEXT PRIMARY KEY,
    description   TEXT NOT NULL,
    actions_json  TEXT NOT NULL CHECK (json_valid(actions_json)),   -- {action: risk}
    available     INTEGER NOT NULL CHECK (available IN (0, 1)),
    unavailable_reason TEXT,
    registered_at REAL NOT NULL
);

CREATE TABLE tool_executions (
    id           INTEGER PRIMARY KEY,
    project_id   TEXT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    subtask_id   TEXT REFERENCES subtasks(id) ON DELETE SET NULL,
    agent        TEXT NOT NULL,
    tool         TEXT NOT NULL,
    action       TEXT NOT NULL,
    args_json    TEXT NOT NULL CHECK (json_valid(args_json)),   -- secrets redacted before storing
    status       TEXT NOT NULL CHECK (status IN ('ok', 'error', 'denied', 'timeout', 'unavailable')),
    output_excerpt TEXT,
    error        TEXT,
    trace_id     TEXT,
    started_at   REAL NOT NULL,
    duration_ms  INTEGER NOT NULL
);
CREATE INDEX tool_exec_project ON tool_executions(project_id, started_at);
CREATE INDEX tool_exec_failures ON tool_executions(tool, action, status);

CREATE TABLE skills (
    id            INTEGER PRIMARY KEY,
    name          TEXT NOT NULL CHECK (name GLOB '[a-z]*'),
    version       INTEGER NOT NULL CHECK (version >= 1),
    description   TEXT NOT NULL,
    definition_json TEXT NOT NULL CHECK (json_valid(definition_json)),
    status        TEXT NOT NULL CHECK (status IN ('proposed', 'tested', 'active', 'rejected', 'retired')),
    source        TEXT NOT NULL,                       -- 'builtin', 'installed', 'self-improvement'
    test_report   TEXT,
    created_at    REAL NOT NULL,
    activated_at  REAL,
    UNIQUE (name, version)
);
CREATE UNIQUE INDEX one_active_skill ON skills(name) WHERE status = 'active';

-- Append-only, hash-chained audit trail. Rows are never updated or deleted (enforced by triggers).
CREATE TABLE audit_events (
    id          INTEGER PRIMARY KEY,
    ts          REAL NOT NULL,
    actor       TEXT NOT NULL,
    action      TEXT NOT NULL,
    target      TEXT NOT NULL,
    project_id  TEXT,
    decision    TEXT NOT NULL CHECK (decision IN ('allow', 'deny', 'info')),
    detail_json TEXT NOT NULL CHECK (json_valid(detail_json)),
    prev_hash   TEXT NOT NULL,
    hash        TEXT NOT NULL UNIQUE
);
CREATE INDEX audit_project ON audit_events(project_id, ts);
CREATE TRIGGER audit_no_update BEFORE UPDATE ON audit_events BEGIN SELECT RAISE(ABORT, 'audit_events is append-only'); END;
CREATE TRIGGER audit_no_delete BEFORE DELETE ON audit_events BEGIN SELECT RAISE(ABORT, 'audit_events is append-only'); END;

CREATE TABLE recovery_events (
    id          INTEGER PRIMARY KEY,
    ts          REAL NOT NULL,
    kind        TEXT NOT NULL CHECK (kind IN ('lease_expired', 'session_lost', 'retry_scheduled', 'dead_lettered',
                                              'requeued', 'resumed_from_checkpoint', 'replanned', 'timeout')),
    subtask_id  TEXT REFERENCES subtasks(id) ON DELETE CASCADE,
    session_id  TEXT,
    detail      TEXT NOT NULL
);
CREATE INDEX recovery_ts ON recovery_events(ts);
