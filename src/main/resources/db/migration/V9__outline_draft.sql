-- AI 大纲草稿会话：澄清问题 → 草稿 → 对话式修改 → 确认落库
CREATE TABLE outline_draft_run (
    id                     TEXT PRIMARY KEY,
    path_id                TEXT NOT NULL REFERENCES learning_path(id) ON DELETE CASCADE,
    status                 TEXT NOT NULL,
    step_count             INTEGER NOT NULL DEFAULT 0,
    max_steps              INTEGER NOT NULL DEFAULT 8,
    responses_json         TEXT,
    pending_questions_json TEXT,
    plan_json              TEXT,
    revision_request       TEXT,
    stop_reason            TEXT,
    created_at             TEXT NOT NULL,
    updated_at             TEXT NOT NULL
);

CREATE INDEX ix_outline_draft_run_path
    ON outline_draft_run(path_id, created_at);

CREATE TABLE outline_draft_step (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    run_id      TEXT NOT NULL REFERENCES outline_draft_run(id) ON DELETE CASCADE,
    step_index  INTEGER NOT NULL,
    type        TEXT NOT NULL,
    title       TEXT NOT NULL,
    content     TEXT NOT NULL,
    created_at  TEXT NOT NULL
);

CREATE INDEX ix_outline_draft_step_run
    ON outline_draft_step(run_id, step_index);
