# MoriTomo Dictionary Pack Builder

This tool converts the pinned open dictionary releases into the read-only SQLite pack consumed by MoriTomo.

## Prerequisites

- Node.js 22.5 or newer
- The source files listed in `sources.lock.json`, extracted under `tools/.cache/sources/extracted`

The expected extracted files are:

```text
tools/.cache/sources/extracted/wnja/wnja-2.1.xml
tools/.cache/sources/extracted/jmdict/jmdict-eng-3.6.2.json
tools/.cache/sources/extracted/kanjidic/kanjidic2-en-3.6.2.json
tools/.cache/wiktionary/extracted/jawiktionary-pages-articles.xml
tools/.cache/sources/kanjium/accents.txt
```

## Build

```powershell
node --max-old-space-size=4096 tools/pack-builder/build.mjs
```

Outputs are written to `tools/dist/`:

- `mori-dict-v1.sqlite`
- `mori-dict-v1.sqlite.gz`
- `mori-dict-v1.manifest.json`

The generated files are ignored by Git because the full dictionary is large and can be rebuilt from pinned sources.

