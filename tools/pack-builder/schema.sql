PRAGMA journal_mode=OFF;
PRAGMA synchronous=OFF;
PRAGMA temp_store=MEMORY;
PRAGMA page_size=4096;

CREATE TABLE meta (
  key TEXT PRIMARY KEY NOT NULL,
  value TEXT NOT NULL
);
CREATE TABLE entries (
  id TEXT PRIMARY KEY NOT NULL,
  headword TEXT NOT NULL,
  reading TEXT NOT NULL,
  normalized_headword TEXT NOT NULL,
  normalized_reading TEXT NOT NULL,
  common INTEGER NOT NULL DEFAULT 0,
  pos_json TEXT NOT NULL DEFAULT '[]',
  source_mask INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE senses (
  id TEXT PRIMARY KEY NOT NULL,
  entry_id TEXT NOT NULL,
  source TEXT NOT NULL,
  definition_language TEXT NOT NULL,
  definition TEXT NOT NULL,
  tags_json TEXT NOT NULL DEFAULT '[]',
  order_index INTEGER NOT NULL
);
CREATE TABLE examples (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  entry_id TEXT NOT NULL,
  source TEXT NOT NULL,
  japanese TEXT NOT NULL,
  translation TEXT NOT NULL DEFAULT ''
);
CREATE TABLE kanji (
  literal TEXT PRIMARY KEY NOT NULL,
  onyomi_json TEXT NOT NULL DEFAULT '[]',
  kunyomi_json TEXT NOT NULL DEFAULT '[]',
  meanings_json TEXT NOT NULL DEFAULT '[]',
  nanori_json TEXT NOT NULL DEFAULT '[]',
  stroke_count INTEGER,
  grade INTEGER,
  frequency INTEGER,
  jlpt INTEGER,
  radical INTEGER
);
CREATE TABLE search_terms (
  term TEXT NOT NULL,
  entry_id TEXT NOT NULL,
  kind TEXT NOT NULL,
  weight INTEGER NOT NULL
);
CREATE TABLE pitch_accents (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  entry_id TEXT NOT NULL,
  reading TEXT NOT NULL,
  accents_json TEXT NOT NULL,
  source TEXT NOT NULL
);
CREATE TABLE entry_notes (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  entry_id TEXT NOT NULL,
  source TEXT NOT NULL,
  label TEXT NOT NULL,
  content TEXT NOT NULL,
  source_url TEXT
);
CREATE TABLE licenses (
  source TEXT PRIMARY KEY NOT NULL,
  name TEXT NOT NULL,
  text TEXT NOT NULL,
  url TEXT NOT NULL
);
CREATE INDEX idx_senses_entry ON senses(entry_id, order_index);
CREATE INDEX idx_examples_entry ON examples(entry_id);
CREATE INDEX idx_search_term ON search_terms(term, weight DESC);
CREATE INDEX idx_entry_normalized ON entries(normalized_headword, normalized_reading);
CREATE INDEX idx_pitch_entry ON pitch_accents(entry_id);
CREATE INDEX idx_notes_entry ON entry_notes(entry_id);
