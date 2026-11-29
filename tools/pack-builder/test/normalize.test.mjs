import assert from "node:assert/strict";
import test from "node:test";

function normalizeJapanese(value) {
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

test("normalizes width, case, spaces and katakana", () => {
  assert.equal(normalizeJapanese(" ＡＢＣ カタカナ "), "abcかたかな");
});

test("preserves kanji and long vowel marks", () => {
  assert.equal(normalizeJapanese("日本語 コーヒー"), "日本語こーひー");
});
