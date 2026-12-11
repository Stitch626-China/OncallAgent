ALTER TABLE auth_sessions ADD COLUMN expires_at TEXT;
CREATE INDEX auth_sessions_expires ON auth_sessions(expires_at);
