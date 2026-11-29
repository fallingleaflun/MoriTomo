import { createHash } from "node:crypto";
import { existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { createReadStream } from "node:fs";
import { createInterface } from "node:readline";
import { basename, dirname, join, resolve } from "node:path";
import { gzipSync } from "node:zlib";
import { DatabaseSync } from "node:sqlite";

const root = resolve(dirname(new URL(import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, "$1")), "..", "..");
const sourceRoot = join(root, "tools", ".cache", "sources");
const extracted = join(sourceRoot, "extracted");
const outDir = join(root, "tools", "dist");
const outDb = join(outDir, "mori-dict-v1.sqlite");
const outGz = join(outDir, "mori-dict-v1.sqlite.gz");
const outManifest = join(outDir, "mori-dict-v1.manifest.json");
const bundledAsset = join(root, "app", "src", "main", "assets", "packs", "mori-core-v1.pack");
const bundledManifest = join(root, "app", "src", "main", "assets", "packs", "mori-core-v1.manifest.json");
const lock = JSON.parse(readFileSync(join(root, "tools", "pack-builder", "sources.lock.json"), "utf8"));
const wiktionaryXml = join(root, "tools", ".cache", "wiktionary", "extracted", "jawiktionary-pages-articles.xml");
const bundledPartSize = 45 * 1024 * 1024;

mkdirSync(outDir, { recursive: true });
mkdirSync(dirname(bundledAsset), { recursive: true });
rmSync(outDb, { force: true });
rmSync(outGz, { force: true });

const db = new DatabaseSync(outDb);
db.exec(readFileSync(join(root, "tools", "pack-builder", "schema.sql"), "utf8"));

const insertEntry = db.prepare(`
  INSERT INTO entries(id, headword, reading, normalized_headword, normalized_reading, common, pos_json, source_mask)
  VALUES (?, ?, ?, ?, ?, ?, ?, ?)
`);
const insertSense = db.prepare(`
  INSERT OR REPLACE INTO senses(id, entry_id, source, definition_language, definition, tags_json, order_index)
  VALUES (?, ?, ?, ?, ?, ?, ?)
`);
const insertExample = db.prepare(`
  INSERT INTO examples(entry_id, source, japanese, translation) VALUES (?, ?, ?, ?)
`);
const insertKanji = db.prepare(`
  INSERT OR REPLACE INTO kanji(literal, onyomi_json, kunyomi_json, meanings_json, nanori_json, stroke_count, grade, frequency, jlpt, radical)
  VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
`);
const insertSearch = db.prepare(`
  INSERT INTO search_terms(term, entry_id, kind, weight) VALUES (?, ?, ?, ?)
`);
const insertPitch = db.prepare(`
  INSERT INTO pitch_accents(entry_id, reading, accents_json, source) VALUES (?, ?, ?, ?)
`);
const insertNote = db.prepare(`
  INSERT INTO entry_notes(entry_id, source, label, content, source_url) VALUES (?, ?, ?, ?, ?)
`);
const insertMeta = db.prepare(`INSERT INTO meta(key, value) VALUES (?, ?)`);
const insertLicense = db.prepare(`INSERT INTO licenses(source, name, text, url) VALUES (?, ?, ?, ?)`);

function decodeXml(value) {
  return value
    .replaceAll("&lt;", "<")
    .replaceAll("&gt;", ">")
    .replaceAll("&quot;", '"')
    .replaceAll("&apos;", "'")
    .replaceAll("&amp;", "&")
    .replace(/&#x([0-9a-f]+);/gi, (_, hex) => String.fromCodePoint(Number.parseInt(hex, 16)))
    .replace(/&#([0-9]+);/g, (_, dec) => String.fromCodePoint(Number.parseInt(dec, 10)));
}

function attributes(text) {
  const result = {};
  for (const match of text.matchAll(/([A-Za-z_:][\w:.-]*)="([^"]*)"/g)) {
    result[match[1]] = decodeXml(match[2]);
  }
  return result;
}

function nodeId(value) {
  return createHash("sha1").update(value).digest("hex").slice(0, 24);
}

export function normalizeJapanese(value) {
  return [...value.normalize("NFKC").toLowerCase()]
    .map((char) => {
      const code = char.codePointAt(0);
      if (code >= 0x30a1 && code <= 0x30f6) {
        return String.fromCodePoint(code - 0x60);
      }
      return char;
    })
    .join("")
    .replace(/\s+/g, "");
}

function keyFor(headword, reading) {
  const normalizedHeadword = normalizeJapanese(headword);
  const normalizedReading = normalizeJapanese(reading || headword);
  return `${normalizedHeadword}\u0000${normalizedReading}`;
}

function ensureEntry(map, headword, reading, sourceMask) {
  if (!headword || !headword.trim()) return null;
  const cleanHeadword = headword.trim();
  const cleanReading = (reading || headword).trim();
  const key = keyFor(cleanHeadword, cleanReading);
  let entry = map.get(key);
  if (!entry) {
    entry = {
      id: `e${nodeId(key)}`,
      headword: cleanHeadword,
      reading: cleanReading,
      normalizedHeadword: normalizeJapanese(cleanHeadword),
      normalizedReading: normalizeJapanese(cleanReading),
      common: false,
      pos: new Set(),
      sourceMask: 0,
      senses: new Map(),
      examples: [],
      notes: [],
      pitchAccents: new Map(),
    };
    map.set(key, entry);
  }
  entry.sourceMask |= sourceMask;
  return entry;
}

function addSense(entry, { id, source, language = "ja", definition, tags = [], order = 0 }) {
  if (!entry || !definition || !definition.trim()) return;
  entry.senses.set(id, {
    id,
    source,
    language,
    definition: definition.trim(),
    tags,
    order,
  });
}

function addSearchTerm(entry, raw, kind) {
  const normalized = normalizeJapanese(raw);
  if (!normalized) return;
  const weights = new Map();
  weights.set(normalized, kind === "headword" ? 120 : 110);
  const chars = [...normalized];
  const maxPrefix = Math.min(chars.length, 20);
  for (let length = 1; length <= maxPrefix; length += 1) {
    const prefix = chars.slice(0, length).join("");
    const weight = kind === "headword" ? 100 - length : 92 - length;
    if (!weights.has(prefix) || weights.get(prefix) < weight) weights.set(prefix, weight);
  }
  if (chars.length <= 20) {
    for (let length = 2; length <= 3; length += 1) {
      for (let start = 0; start + length <= chars.length; start += 1) {
        const gram = chars.slice(start, start + length).join("");
        if (!weights.has(gram)) weights.set(gram, 35 + length);
      }
    }
  }
  for (const [term, weight] of weights) {
    insertSearch.run(term, entry.id, kind, weight);
  }
}

function parseWnja() {
  const xmlPath = join(extracted, "wnja", "wnja-2.1.xml");
  const xml = readFileSync(xmlPath, "utf8");
  const synsets = new Map();
  const synsetPattern = /<Synset\b([^>]*)>([\s\S]*?)<\/Synset>/g;
  for (const match of xml.matchAll(synsetPattern)) {
    const attrs = attributes(match[1]);
    const body = match[2];
    const definitions = [...body.matchAll(/<Definition\b[^>]*>([\s\S]*?)<\/Definition>/g)]
      .map((item) => decodeXml(item[1]).trim())
      .filter(Boolean);
    const examples = [...body.matchAll(/<Example\b[^>]*>([\s\S]*?)<\/Example>/g)]
      .map((item) => decodeXml(item[1]).trim())
      .filter(Boolean);
    synsets.set(attrs.id, { pos: attrs.partOfSpeech ?? "", definitions, examples });
  }
  if (synsets.size < 50_000) throw new Error(`WordNet synset count too low: ${synsets.size}`);

  const entries = new Map();
  const lexicalPattern = /<LexicalEntry\b([^>]*)>([\s\S]*?)<\/LexicalEntry>/g;
  let lexicalCount = 0;
  for (const match of xml.matchAll(lexicalPattern)) {
    const attrs = attributes(match[1]);
    const body = match[2];
    const lemmaMatch = body.match(/<Lemma\b([^>]*)\/?>/);
    if (!lemmaMatch) continue;
    const lemma = attributes(lemmaMatch[1]);
    const headword = lemma.writtenForm ?? "";
    const pos = lemma.partOfSpeech ?? "";
    const forms = [...body.matchAll(/<Form\b([^>]*)\/?>/g)].map((item) => attributes(item[1]));
    const reading = forms.find((item) => item.script === "hira")?.writtenForm
      ?? forms.find((item) => item.script === "kana")?.writtenForm
      ?? (/^[\p{Script=Hiragana}\p{Script=Katakana}ー]+$/u.test(headword) ? headword : "");
    const entry = ensureEntry(entries, headword, reading || headword, 1);
    if (!entry) continue;
    entry.pos.add(pos);
    const senseTags = [...body.matchAll(/<Sense\b([^>]*)>/g)].map((item) => attributes(item[1]));
    for (const senseAttrs of senseTags) {
      const synsetId = senseAttrs.synset;
      const synset = synsets.get(synsetId);
      if (!synset) continue;
      const definition = synset.definitions.join("；");
      addSense(entry, {
        id: `wn:${senseAttrs.id ?? `${entry.id}:${synsetId}`}`,
        source: "WordNet",
        definition,
        tags: [synset.pos],
      });
      for (const example of synset.examples) {
        entry.examples.push({ source: "WordNet", japanese: example, translation: "" });
      }
    }
    lexicalCount += 1;
  }
  if (lexicalCount < 50_000) throw new Error(`WordNet lexical entry count too low: ${lexicalCount}`);
  return entries;
}

function parseJmdict(entries) {
  const path = join(extracted, "jmdict", "jmdict-eng-3.6.2.json");
  const jmdict = JSON.parse(readFileSync(path, "utf8"));
  let matched = 0;
  for (const word of jmdict.words) {
    const writings = word.kanji.length > 0 ? word.kanji : word.kana.map((item) => ({ ...item, text: item.text }));
    const readings = word.kana.map((item) => item.text);
    const common = word.kanji.some((item) => item.common) || word.kana.some((item) => item.common);
    const pos = [...new Set(word.sense.flatMap((sense) => sense.partOfSpeech ?? []))];
    for (const writing of writings) {
      const candidates = readings.length > 0 ? readings : [writing.text];
      for (const reading of candidates) {
        let entry = entries.get(keyFor(writing.text, reading));
        if (!entry && !common) continue;
        if (!entry) entry = ensureEntry(entries, writing.text, reading, 2);
        if (!entry) continue;
        entry.sourceMask |= 2;
        entry.common ||= common;
        for (const item of pos) entry.pos.add(item);
        word.sense.forEach((sense, index) => {
          const gloss = (sense.gloss ?? []).map((item) => item.text).filter(Boolean).join("; ");
          addSense(entry, {
            id: `jm:${word.id}:${index}`,
            source: "JMdict",
            language: "en",
            definition: gloss,
            tags: sense.misc ?? [],
            order: index,
          });
        });
        matched += 1;
      }
    }
  }
  if (matched < 10_000) throw new Error(`JMdict matched entries too low: ${matched}`);
  return { entries, tags: jmdict.tags };
}

function isJapaneseLanguageHeading(heading) {
  return /\{\{\s*L\s*\|\s*ja\s*\}\}/i.test(heading)
    || /\{\{\s*ja\s*\}\}/i.test(heading)
    || /日本語/.test(heading);
}

function positionTagFromHeading(heading) {
  if (/名詞|\bnoun\b/i.test(heading)) return "名詞";
  if (/動詞|\bverb\b/i.test(heading)) return "動詞";
  if (/形容動詞|adjectivenoun/i.test(heading)) return "形容動詞";
  if (/形容詞|adjective/i.test(heading)) return "形容詞";
  if (/副詞|adverb/i.test(heading)) return "副詞";
  if (/助動詞/i.test(heading)) return "助動詞";
  if (/助詞/i.test(heading)) return "助詞";
  if (/接続詞|conjunction/i.test(heading)) return "接続詞";
  if (/感動詞|interjection/i.test(heading)) return "感動詞";
  if (/連体詞/i.test(heading)) return "連体詞";
  if (/代名詞|pronoun/i.test(heading)) return "代名詞";
  if (/接頭辞|prefix/i.test(heading)) return "接頭辞";
  if (/接尾辞|suffix/i.test(heading)) return "接尾辞";
  if (/慣用句|成句|ことわざ/i.test(heading)) return "慣用句";
  if (/idiom/i.test(heading)) return "慣用句";
  return "";
}

function cleanWikitext(value) {
  let text = value;
  for (let depth = 0; depth < 8 && text.includes("{{"); depth += 1) {
    const replaced = text.replace(/\{\{([^{}]*)\}\}/g, (_, body) => {
      const parts = body.split("|").map((part) => part.trim());
      const name = (parts[0] ?? "").toLowerCase();
      const values = parts.slice(1);
      if (["l", "m", "mention", "link"].includes(name)) {
        return values.length > 1 ? values.at(-1) : (values[0] ?? "");
      }
      if (name === "ja-wagokanji" || name === "wagokanji") {
        return values[0] ? `漢字表記：${values[0]}` : "";
      }
      if (name === "wagokanji of") {
        return values[0] ? `かな表記：${values[0]}` : "";
      }
      if (["lb", "label", "context"].includes(name)) {
        const labels = values.filter((part) => part && !part.includes("=") && part !== "ja");
        return labels.length ? `（${labels.join("、")}）` : "";
      }
      if (["ref", "references", "cite"].includes(name)) return "";
      return values
        .filter((part) => part && !part.includes("="))
        .at(-1) ?? "";
    });
    if (replaced === text) break;
    text = replaced;
  }
  text = text
    .replace(/\[\[(?:File|Image|ファイル|画像|Category|カテゴリ):[^\]]*\]\]/gi, "")
    .replace(/\[\[([^\]|]+)\|([^\]]+)\]\]/g, "$2")
    .replace(/\[\[([^\]]+)\]\]/g, "$1")
    .replace(/\[(?:https?:\/\/\S+)\s+([^\]]+)\]/g, "$1")
    .replace(/<ref[^>]*>[\s\S]*?<\/ref>/gi, "")
    .replace(/<[^>]+>/g, "")
    .replace(/'''?/g, "")
    .replace(/^[\s:;*#]+/, "")
    .replace(/\s+/g, " ")
    .trim();
  return text;
}

function wiktionaryReading(content, title) {
  const patterns = [
    /\{\{kana-DEFAULTSORT\|([^}|]+)/i,
    /\{\{ja-DEFAULTSORT\|([^}|]+)/i,
    /\{\{DEFAULTSORT:([^}|]+)/i,
    /\{\{ja-wagokanji\|([^}|]+)/i,
    /\{\{ja-idiom\|([^}|]+)/i,
  ];
  for (const pattern of patterns) {
    const value = content.match(pattern)?.[1]?.trim();
    if (value) return value;
  }
  if (/^[\p{Script=Hiragana}\p{Script=Katakana}ー]+$/u.test(title)) return title;
  return title;
}

function japaneseSections(content) {
  const headings = [...content.matchAll(/^(={2,6})\s*(.*?)\s*\1\s*$/gm)];
  const sections = [];
  for (let index = 0; index < headings.length; index += 1) {
    const heading = headings[index];
    if (heading[1].length !== 2 || !isJapaneseLanguageHeading(heading[2])) continue;
    const next = headings.slice(index + 1).find((item) => item[1].length === 2);
    const start = (heading.index ?? 0) + heading[0].length;
    const end = next?.index ?? content.length;
    sections.push(content.slice(start, end));
  }
  return sections;
}

function isEtymologyHeading(heading) {
  return /語源|由来|etymology/i.test(heading);
}

function wiktionaryPageUrl(title) {
  return `https://ja.wiktionary.org/wiki/${encodeURIComponent(title.replaceAll(" ", "_"))}`;
}

function findOrCreateWiktionaryEntry(entries, headwordIndex, title, reading) {
  let entry = entries.get(keyFor(title, reading));
  if (!entry) {
    const candidates = headwordIndex.get(normalizeJapanese(title)) ?? [];
    entry = candidates.find((candidate) => candidate.common)
      ?? candidates[0];
  }
  if (!entry) {
    entry = ensureEntry(entries, title, reading || title, 4);
    if (entry) {
      const key = normalizeJapanese(title);
      const bucket = headwordIndex.get(key) ?? [];
      bucket.push(entry);
      headwordIndex.set(key, bucket);
    }
  }
  if (entry) entry.sourceMask |= 4;
  return entry;
}

async function parseWiktionary(entries) {
  if (!existsSync(wiktionaryXml)) {
    throw new Error(`Wiktionary XML not found: ${wiktionaryXml}`);
  }
  const headwordIndex = new Map();
  for (const entry of entries.values()) {
    const bucket = headwordIndex.get(entry.normalizedHeadword) ?? [];
    bucket.push(entry);
    headwordIndex.set(entry.normalizedHeadword, bucket);
  }

  const input = createInterface({
    input: createReadStream(wiktionaryXml, { encoding: "utf8" }),
    crlfDelay: Infinity,
  });
  let inPage = false;
  let inText = false;
  let namespace = "";
  let pageId = "";
  let title = "";
  let contentLines = [];
  let japanesePages = 0;
  let addedSenses = 0;
  let addedExamples = 0;
  let addedNotes = 0;

  for await (const line of input) {
    if (!inPage) {
      if (line.includes("<page>")) {
        inPage = true;
        inText = false;
        namespace = "";
        pageId = "";
        title = "";
        contentLines = [];
      }
      continue;
    }
    if (line.includes("</page>")) {
      if (namespace === "0") {
        const titleText = decodeXml(title).trim();
        const content = decodeXml(contentLines.join("\n"));
        const sections = japaneseSections(content);
        if (titleText && sections.length > 0) {
          japanesePages += 1;
          const reading = wiktionaryReading(content, titleText);
          const entry = findOrCreateWiktionaryEntry(entries, headwordIndex, titleText, reading);
          let position = "";
          let senseIndex = 0;
          let note = null;
          const flushNote = () => {
            if (!note) return;
            const content = note.lines.join("\n").trim().slice(0, 4_000);
            if (content) {
              entry.notes.push({
                source: "Wiktionary",
                label: note.label,
                content,
                sourceUrl: note.sourceUrl,
              });
              addedNotes += 1;
            }
            note = null;
          };
          for (const section of sections) {
            for (const sectionLine of section.split(/\r?\n/)) {
              const headingMatch = sectionLine.match(/^(={3,6})\s*(.*?)\s*\1\s*$/);
              if (headingMatch) {
                flushNote();
                position = positionTagFromHeading(headingMatch[2]);
                if (isEtymologyHeading(headingMatch[2])) {
                  note = {
                    label: cleanWikitext(headingMatch[2]) || "語源",
                    lines: [],
                    sourceUrl: wiktionaryPageUrl(titleText),
                  };
                }
                continue;
              }
              if (note) {
                if (!/^\s*\[\[(?:Category|カテゴリ):/i.test(sectionLine)) {
                  const noteLine = cleanWikitext(sectionLine);
                  if (noteLine.length >= 2) note.lines.push(noteLine);
                }
                continue;
              }
              const definitionMatch = sectionLine.match(/^#{1,2}(?![#*:])\s*(.+)$/);
              if (definitionMatch) {
                const definition = cleanWikitext(definitionMatch[1]);
                if (definition.length < 2) continue;
                const linePosition = position || positionTagFromHeading(definitionMatch[1]);
                addSense(entry, {
                  id: `wiktionary:${pageId}:${senseIndex}`,
                  source: "Wiktionary",
                  definition,
                  tags: linePosition ? [linePosition] : [],
                  order: senseIndex,
                });
                if (linePosition) entry.pos.add(linePosition);
                senseIndex += 1;
                addedSenses += 1;
                continue;
              }
              const exampleMatch = sectionLine.match(/^#[*:]\s*(.+)$/);
              if (exampleMatch && entry.examples.length < 8) {
                const example = cleanWikitext(exampleMatch[1]);
                if (example.length >= 4) {
                  entry.examples.push({ source: "Wiktionary", japanese: example, translation: "" });
                  addedExamples += 1;
                }
              }
            }
          }
          flushNote();
        }
      }
      inPage = false;
      inText = false;
      continue;
    }
    if (!inText) {
      const titleMatch = line.match(/<title>([\s\S]*?)<\/title>/);
      if (titleMatch) title = titleMatch[1];
      const namespaceMatch = line.match(/<ns>(\d+)<\/ns>/);
      if (namespaceMatch) namespace = namespaceMatch[1];
      const pageIdMatch = line.match(/<id>(\d+)<\/id>/);
      if (pageIdMatch && !pageId) pageId = pageIdMatch[1];
      const textOpen = line.match(/<text\b[^>]*>([\s\S]*)$/);
      if (textOpen) {
        inText = true;
        const remainder = textOpen[1];
        const close = remainder.indexOf("</text>");
        if (close >= 0) {
          contentLines.push(remainder.slice(0, close));
          inText = false;
        } else {
          contentLines.push(remainder);
        }
      }
      continue;
    }
    const close = line.indexOf("</text>");
    if (close >= 0) {
      contentLines.push(line.slice(0, close));
      inText = false;
    } else {
      contentLines.push(line);
    }
  }
  return { japanesePages, addedSenses, addedExamples, addedNotes };
}

function parseKanjidic() {
  const path = join(extracted, "kanjidic", "kanjidic2-en-3.6.2.json");
  const source = JSON.parse(readFileSync(path, "utf8"));
  let count = 0;
  for (const item of source.characters) {
    const groups = item.readingMeaning?.groups ?? [];
    const readings = groups.flatMap((group) => group.readings ?? []);
    const meanings = groups.flatMap((group) => group.meanings ?? [])
      .filter((meaning) => meaning.lang === "en")
      .map((meaning) => meaning.value);
    const nanori = [...new Set(groups.flatMap((group) => group.nanori ?? []))];
    insertKanji.run(
      item.literal,
      JSON.stringify(readings.filter((reading) => reading.type === "ja_on").map((reading) => reading.value)),
      JSON.stringify(readings.filter((reading) => reading.type === "ja_kun").map((reading) => reading.value)),
      JSON.stringify([...new Set(meanings)]),
      JSON.stringify(nanori),
      item.misc?.strokeCounts?.[0] ?? null,
      item.misc?.grade ?? null,
      item.misc?.frequency ?? null,
      item.misc?.jlptLevel ?? null,
      item.radicals?.[0]?.value ?? null,
    );
    count += 1;
  }
  if (count < 10_000) throw new Error(`KANJIDIC2 entry count too low: ${count}`);
  return count;
}

function parseKanjium(entries) {
  const path = join(root, "tools", ".cache", "sources", "kanjium", "accents.txt");
  const headwordIndex = new Map();
  for (const entry of entries.values()) {
    const bucket = headwordIndex.get(entry.normalizedHeadword) ?? [];
    bucket.push(entry);
    headwordIndex.set(entry.normalizedHeadword, bucket);
  }
  let matched = 0;
  let unmatched = 0;
  for (const rawLine of readFileSync(path, "utf8").split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line) continue;
    const [headword, reading, accentText] = line.split("\t");
    if (!headword || !reading || !accentText) continue;
    let entry = entries.get(keyFor(headword, reading));
    if (!entry) {
      const candidates = headwordIndex.get(normalizeJapanese(headword)) ?? [];
      entry = candidates.find((candidate) => candidate.normalizedReading === normalizeJapanese(reading))
        ?? candidates.find((candidate) => candidate.common)
        ?? candidates[0];
    }
    if (!entry) {
      unmatched += 1;
      continue;
    }
    const accents = [...new Set(
      accentText.split(",").map((value) => Number.parseInt(value.trim(), 10)).filter(Number.isFinite),
    )];
    if (accents.length === 0) continue;
    const key = normalizeJapanese(reading);
    const existing = entry.pitchAccents.get(key);
    entry.pitchAccents.set(key, {
      reading,
      accents: [...new Set([...(existing?.accents ?? []), ...accents])],
      source: "Kanjium",
    });
    matched += 1;
  }
  return { matched, unmatched };
}

function writeEntries(entries) {
  db.exec("BEGIN");
  let senseCount = 0;
  let exampleCount = 0;
  let pitchAccentCount = 0;
  let noteCount = 0;
  for (const entry of entries.values()) {
    insertEntry.run(
      entry.id,
      entry.headword,
      entry.reading,
      entry.normalizedHeadword,
      entry.normalizedReading,
      entry.common ? 1 : 0,
      JSON.stringify([...entry.pos].filter(Boolean)),
      entry.sourceMask,
    );
    let order = 0;
    for (const sense of entry.senses.values()) {
      insertSense.run(
        sense.id,
        entry.id,
        sense.source,
        sense.language,
        sense.definition,
        JSON.stringify(sense.tags ?? []),
        order,
      );
      order += 1;
      senseCount += 1;
    }
    for (const example of entry.examples.slice(0, 6)) {
      insertExample.run(entry.id, example.source, example.japanese, example.translation);
      exampleCount += 1;
    }
    for (const pitch of entry.pitchAccents.values()) {
      insertPitch.run(entry.id, pitch.reading, JSON.stringify(pitch.accents), pitch.source);
      pitchAccentCount += 1;
    }
    for (const note of entry.notes) {
      insertNote.run(
        entry.id,
        note.source,
        note.label,
        note.content,
        note.sourceUrl ?? null,
      );
      noteCount += 1;
    }
    addSearchTerm(entry, entry.headword, "headword");
    addSearchTerm(entry, entry.reading, "reading");
  }
  db.exec("COMMIT");
  return { senseCount, exampleCount, pitchAccentCount, noteCount };
}

console.log("Parsing Japanese WordNet 2.1...");
let entries = parseWnja();
console.log(`WordNet entries: ${entries.size}`);

console.log("Merging JMdict 3.6.2...");
const jmResult = parseJmdict(entries);
entries = jmResult.entries;
console.log(`Merged entries: ${entries.size}`);

console.log("Merging Japanese Wiktionary...");
const wiktionaryStats = await parseWiktionary(entries);
console.log(
  `Wiktionary Japanese pages: ${wiktionaryStats.japanesePages}, ` +
  `senses: ${wiktionaryStats.addedSenses}, examples: ${wiktionaryStats.addedExamples}, ` +
  `etymologies: ${wiktionaryStats.addedNotes}, merged entries: ${entries.size}`,
);

console.log("Merging Kanjium pitch accents...");
const pitchStats = parseKanjium(entries);
console.log(`Kanjium matched: ${pitchStats.matched}, unmatched: ${pitchStats.unmatched}`);

console.log("Writing entries and search index...");
const counts = writeEntries(entries);

console.log("Writing KANJIDIC2...");
const kanjiCount = parseKanjidic();

const packVersion = "2026.11.29-wiktionary-pitch-etymology";
const metadata = {
  schema_version: "1",
  pack_id: "mori-core",
  pack_version: packVersion,
  title: "MoriTomo Core Japanese Dictionary",
  description: "Japanese WordNet 2.1, JMdict, KANJIDIC2 and Japanese Wiktionary bundled for offline Japanese lookup.",
  languages: "ja,en",
  entry_count: String(entries.size),
  sense_count: String(counts.senseCount),
  example_count: String(counts.exampleCount),
  pitch_accent_count: String(counts.pitchAccentCount),
  etymology_count: String(counts.noteCount),
  kanji_count: String(kanjiCount),
  wordnet_version: lock.sources.wordnet.version,
  jmdict_version: lock.sources.jmdict.version,
  wiktionary_version: lock.sources.wiktionary.version,
  kanjium_version: lock.sources.kanjium.version,
  licenses_json: JSON.stringify(Object.values(lock.sources).map((source) => ({
    name: source.name,
    version: source.version,
    license: source.license,
    url: source.url,
  }))),
};
for (const [key, value] of Object.entries(metadata)) insertMeta.run(key, value);

const wordnetLicense = readFileSync(join(extracted, "wnja", "LICENSE"), "utf8");
insertLicense.run(
  "wordnet",
  lock.sources.wordnet.name,
  wordnetLicense,
  lock.sources.wordnet.url,
);
insertLicense.run(
  "jmdict",
  lock.sources.jmdict.name,
  "JMdict data is licensed under Creative Commons Attribution-ShareAlike 4.0 International. " +
    "Copyright Electronic Dictionary Research and Development Group and contributors. " +
    "License: https://creativecommons.org/licenses/by-sa/4.0/",
  lock.sources.jmdict.url,
);
insertLicense.run(
  "kanjidic2",
  lock.sources.kanjidic2.name,
  "KANJIDIC2 data is licensed under Creative Commons Attribution-ShareAlike 4.0 International. " +
    "Copyright Electronic Dictionary Research and Development Group and contributors. " +
    "License: https://creativecommons.org/licenses/by-sa/4.0/",
  lock.sources.kanjidic2.url,
);
insertLicense.run(
  "wiktionary",
  lock.sources.wiktionary.name,
  "Japanese Wiktionary content is licensed under Creative Commons Attribution-ShareAlike 4.0 " +
    "and the GNU Free Documentation License where applicable. Retain attribution to Wikimedia " +
    "contributors and share adapted dictionary data under compatible terms. " +
    "License: https://creativecommons.org/licenses/by-sa/4.0/",
  lock.sources.wiktionary.url,
);
insertLicense.run(
  "kanjium",
  lock.sources.kanjium.name,
  "Pitch accent data from Kanjium is licensed under Creative Commons Attribution-ShareAlike 4.0. " +
    "Pitch accent notation and additions were provided by Uros O. through the Kanjium free database. " +
    "License: https://creativecommons.org/licenses/by-sa/4.0/",
  "https://github.com/mifunetoshiro/kanjium",
);

db.exec("ANALYZE; PRAGMA optimize; VACUUM;");
db.close();

const raw = readFileSync(outDb);
const compressed = gzipSync(raw, { level: 9 });
writeFileSync(outGz, compressed);
const manifest = {
  schemaVersion: 1,
  packId: metadata.pack_id,
  packVersion: metadata.pack_version,
  title: metadata.title,
  url: basename(outGz),
  sha256: createHash("sha256").update(compressed).digest("hex"),
  size: compressed.length,
  uncompressedSize: raw.length,
  entryCount: entries.size,
  senseCount: counts.senseCount,
  exampleCount: counts.exampleCount,
  pitchAccentCount: counts.pitchAccentCount,
  etymologyCount: counts.noteCount,
  kanjiCount,
  sources: metadata.licenses_json,
};
writeFileSync(outManifest, `${JSON.stringify(manifest, null, 2)}\n`);

rmSync(bundledAsset, { force: true });
for (let part = 1; part <= 32; part += 1) {
  rmSync(`${bundledAsset}.${String(part).padStart(3, "0")}`, { force: true });
}
let bundledParts = 0;
for (let offset = 0; offset < compressed.length; offset += bundledPartSize) {
  bundledParts += 1;
  const partPath = `${bundledAsset}.${String(bundledParts).padStart(3, "0")}`;
  writeFileSync(partPath, compressed.subarray(offset, offset + bundledPartSize));
}
writeFileSync(
  bundledManifest,
  `${JSON.stringify({ ...manifest, bundledParts }, null, 2)}\n`,
);

console.log(JSON.stringify({ outDb, outGz, outManifest, bundledParts, ...manifest }, null, 2));

