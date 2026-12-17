CREATE VIRTUAL TABLE knowledge_chunks_fts USING fts5(
  content,
  content='knowledge_chunks',
  content_rowid='rowid',
  tokenize='trigram'
);
CREATE TRIGGER knowledge_chunks_fts_ai AFTER INSERT ON knowledge_chunks BEGIN
  INSERT INTO knowledge_chunks_fts(rowid, content) VALUES (new.rowid, new.content);
END;
CREATE TRIGGER knowledge_chunks_fts_ad AFTER DELETE ON knowledge_chunks BEGIN
  INSERT INTO knowledge_chunks_fts(knowledge_chunks_fts, rowid, content) VALUES ('delete', old.rowid, old.content);
END;
INSERT INTO knowledge_chunks_fts(knowledge_chunks_fts) VALUES ('rebuild');
