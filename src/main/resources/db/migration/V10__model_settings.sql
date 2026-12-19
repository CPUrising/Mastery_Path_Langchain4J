CREATE TABLE model_provider (
    id       TEXT PRIMARY KEY,
    name     TEXT NOT NULL,
    base_url TEXT NOT NULL,
    api_key  TEXT NOT NULL
);

CREATE TABLE model_selection (
    kind            TEXT PRIMARY KEY CHECK (kind IN ('CHAT', 'EMBEDDING')),
    provider_id     TEXT NOT NULL REFERENCES model_provider(id),
    model_name      TEXT NOT NULL,
    dimension       INTEGER,
    collection_name TEXT
);

CREATE TABLE library_embedding (
    library_id      TEXT PRIMARY KEY REFERENCES knowledge_library(id) ON DELETE CASCADE,
    provider_id     TEXT REFERENCES model_provider(id),
    model_name      TEXT NOT NULL,
    dimension       INTEGER NOT NULL,
    collection_name TEXT NOT NULL
);
