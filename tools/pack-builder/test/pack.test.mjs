import assert from "node:assert/strict";
import { existsSync } from "node:fs";
import { join, resolve } from "node:path";
import test from "node:test";
import { DatabaseSync } from "node:sqlite";

const root = resolve(new URL("../../..", import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, "$1"));
const databasePath = join(root, "tools", "dist", "mori-dict-v1.sqlite");

test("generated core pack contains the required sources and counts", { skip: !existsSync(databasePath) }, () => {
  const db = new DatabaseSync(databasePath, { readOnly: true });
  try {
    const meta = Object.fromEntries(db.prepare("SELECT key, value FROM meta").all().map((row) => [row.key, row.value]));
    assert.equal(meta.schema_version, "1");
    assert.equal(meta.pack_id, "mori-core");
    assert.ok(Number(meta.entry_count) > 200_000);
    assert.ok(Number(meta.sense_count) > 450_000);
    assert.ok(Number(meta.example_count) > 120_000);
    assert.ok(Number(meta.kanji_count) > 10_000);
    assert.ok(Number(meta.pitch_accent_count) > 70_000);
    assert.ok(Number(meta.etymology_count) > 800);
    assert.equal(meta.wiktionary_version, "2026-11-01");
  } finally {
    db.close();
  }
});

test("Wiktionary etymologies retain source links", { skip: !existsSync(databasePath) }, () => {
  const db = new DatabaseSync(databasePath, { readOnly: true });
  try {
    const row = db.prepare(
      "SELECT n.label, n.content, n.source, n.source_url FROM entry_notes n " +
      "JOIN entries e ON e.id = n.entry_id WHERE e.headword = '杞憂' LIMIT 1",
    ).get();
    assert.equal(row.source, "Wiktionary");
    assert.match(row.content, /中国/);
    assert.match(row.source_url, /^https:\/\/ja\.wiktionary\.org\/wiki\//);
  } finally {
    db.close();
  }
});

test("Kanjium numeric pitch accents are available", { skip: !existsSync(databasePath) }, () => {
  const db = new DatabaseSync(databasePath, { readOnly: true });
  try {
    const pitch = db.prepare(
      "SELECT p.accents_json, p.source FROM pitch_accents p " +
      "JOIN entries e ON e.id = p.entry_id WHERE e.headword = '食べる' LIMIT 1",
    ).get();
    assert.equal(pitch.accents_json, "[2]");
    assert.equal(pitch.source, "Kanjium");
  } finally {
    db.close();
  }
});

test("Japanese Wiktionary senses and entries are present", { skip: !existsSync(databasePath) }, () => {
  const db = new DatabaseSync(databasePath, { readOnly: true });
  try {
    const count = db.prepare(
      "SELECT COUNT(*) AS count FROM senses WHERE source = 'Wiktionary'",
    ).get().count;
    const sample = db.prepare(
      "SELECT definition FROM senses WHERE source = 'Wiktionary' AND entry_id IN " +
      "(SELECT id FROM entries WHERE headword = '杞憂') LIMIT 1",
    ).get();
    assert.ok(count > 180_000);
    assert.match(sample.definition, /心配/);
  } finally {
    db.close();
  }
});

test("common Japanese search keys resolve", { skip: !existsSync(databasePath) }, () => {
  const db = new DatabaseSync(databasePath, { readOnly: true });
  try {
    for (const query of ["食べる", "行く", "美しい", "日本語"]) {
      const rows = db.prepare("SELECT entry_id FROM search_terms WHERE term = ? LIMIT 1").all(query);
      assert.equal(rows.length, 1, `missing search term: ${query}`);
    }
  } finally {
    db.close();
  }
});

test("Japanese definitions and examples are present", { skip: !existsSync(databasePath) }, () => {
  const db = new DatabaseSync(databasePath, { readOnly: true });
  try {
    const definition = db.prepare(
      "SELECT definition FROM senses WHERE definition_language = 'ja' LIMIT 1",
    ).get();
    const example = db.prepare("SELECT japanese FROM examples LIMIT 1").get();
    assert.ok(definition?.definition?.length > 0);
    assert.ok(example?.japanese?.length > 0);
  } finally {
    db.close();
  }
});
