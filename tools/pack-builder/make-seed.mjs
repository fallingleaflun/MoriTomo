import { createHash } from "node:crypto";
import { copyFileSync, mkdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { gzipSync } from "node:zlib";
import { DatabaseSync } from "node:sqlite";

const root = resolve(dirname(new URL(import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, "$1")), "..", "..");
const source = join(root, "tools", "dist", "mori-dict-v1.sqlite");
const outputDb = join(root, "tools", "dist", "mori-seed-v1.sqlite");
const outputGz = join(root, "tools", "dist", "mori-seed-v1.sqlite.gz");
const outputAsset = join(root, "app", "src", "main", "assets", "seed", "mori-seed-v1.sqlite");
const outputManifest = join(root, "tools", "dist", "mori-seed-v1.manifest.json");
const legacyGzipAsset = join(root, "app", "src", "main", "assets", "seed", "mori-seed-v1.sqlite.gz");

mkdirSync(dirname(outputGz), { recursive: true });
mkdirSync(dirname(outputAsset), { recursive: true });
rmSync(outputDb, { force: true });
rmSync(outputGz, { force: true });
rmSync(outputAsset, { force: true });
rmSync(legacyGzipAsset, { force: true });

const db = new DatabaseSync(outputDb);
db.exec(readFileSync(join(root, "tools", "pack-builder", "schema.sql"), "utf8"));
db.exec(`ATTACH DATABASE '${source.replaceAll("'", "''")}' AS source`);

const preferred = [
  "食べる", "行く", "美しい", "日本語", "学校", "先生", "学生", "猫", "犬", "本",
  "水", "大きい", "静か", "勉強", "する", "来る", "見る", "話す", "読む", "書く",
  "言葉", "辞書", "可能", "実体", "時間", "今日", "明日", "人", "家", "友達",
];
const placeholders = preferred.map(() => "?").join(",");
const statement = db.prepare(`
  INSERT OR IGNORE INTO entries
  SELECT * FROM source.entries
  WHERE headword IN (${placeholders})
     OR id IN (SELECT id FROM source.entries WHERE common = 1 ORDER BY headword LIMIT 120)
`);
statement.run(...preferred);

db.exec(`
  INSERT OR IGNORE INTO senses SELECT * FROM source.senses WHERE entry_id IN (SELECT id FROM entries);
  INSERT OR IGNORE INTO examples SELECT * FROM source.examples WHERE entry_id IN (SELECT id FROM entries);
  INSERT OR IGNORE INTO search_terms SELECT * FROM source.search_terms WHERE entry_id IN (SELECT id FROM entries);
  INSERT OR IGNORE INTO pitch_accents SELECT * FROM source.pitch_accents WHERE entry_id IN (SELECT id FROM entries);
  INSERT OR IGNORE INTO entry_notes SELECT * FROM source.entry_notes WHERE entry_id IN (SELECT id FROM entries);
  INSERT OR IGNORE INTO kanji SELECT * FROM source.kanji;
  INSERT OR IGNORE INTO licenses SELECT * FROM source.licenses;
  INSERT INTO meta SELECT * FROM source.meta;
`);

const entryCount = db.prepare("SELECT COUNT(*) AS count FROM entries").get().count;
const senseCount = db.prepare("SELECT COUNT(*) AS count FROM senses").get().count;
const exampleCount = db.prepare("SELECT COUNT(*) AS count FROM examples").get().count;
db.prepare("UPDATE meta SET value = ? WHERE key = 'entry_count'").run(String(entryCount));
db.prepare("UPDATE meta SET value = ? WHERE key = 'sense_count'").run(String(senseCount));
db.prepare("UPDATE meta SET value = ? WHERE key = 'example_count'").run(String(exampleCount));
db.prepare("UPDATE meta SET value = ? WHERE key = 'pack_version'").run("2026.11.29-seed");
db.exec("ANALYZE; PRAGMA optimize; VACUUM; DETACH DATABASE source;");
db.close();

const raw = readFileSync(outputDb);
const compressed = gzipSync(raw, { level: 9 });
writeFileSync(outputGz, compressed);
copyFileSync(outputDb, outputAsset);
const manifest = {
  schemaVersion: 1,
  packId: "mori-seed",
  packVersion: "2026.11.29-seed",
  entryCount,
  senseCount,
  exampleCount,
  sha256: createHash("sha256").update(compressed).digest("hex"),
  size: compressed.length,
  uncompressedSize: raw.length,
};
writeFileSync(outputManifest, `${JSON.stringify(manifest, null, 2)}\n`);
console.log(JSON.stringify(manifest, null, 2));

