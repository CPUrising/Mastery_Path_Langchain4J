CREATE TABLE chat_attachment (
    id TEXT PRIMARY KEY NOT NULL,
    message_id INTEGER NOT NULL REFERENCES chat_message(id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    filename TEXT NOT NULL,
    content_type TEXT NOT NULL,
    bytes BLOB NOT NULL
);
CREATE INDEX ix_chat_attachment_message ON chat_attachment(message_id, position);
