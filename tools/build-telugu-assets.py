#!/usr/bin/env python3
"""Builds the Telugu app's bundled data files. Standard library only.

    python3 tools/build-telugu-assets.py cross_references.txt eng-kjv.osis.xml

Both inputs are files My Bible downloads at runtime:
  cross_references.txt  openbible.info (CC-BY)
      https://raw.githubusercontent.com/anAgent/bible_databases/master/cross_references.txt
  eng-kjv.osis.xml      the King James text (public domain), read only to choose
      photos, never bundled
      https://raw.githubusercontent.com/seven1m/open-bibles/master/eng-kjv.osis.xml

The Telugu text is My Bible's: app/src/main/assets/telugu/ and telugu_together.json.

Output, in telugu/src/main/assets/:
  bible.txt   66 lines of comma-separated verse counts per chapter (one line per
              book), then one line per verse in canonical order. Verses the Telugu
              prints as one (Genesis 1:17-18) are whole on the first one's line,
              followed by a tab and how many verses it is; the others' lines are empty.
  xrefs.bin   Big-endian. For every verse: u16 reference count. Then, for every
              reference: u16 target verse index, u8 extra verses in its range.
              References are sorted most-voted first. Verses printed as one have
              theirs together, on the first.
  scenes.txt  One character per verse: which of SCENE_WORDS its King James text
              names (its place in the list), or "." for none. Verse Scroll picks the
              photo by it, so a verse has the same photo here as in My Bible.
"""
import json, re, struct, sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app/src/main/assets"
OUT = ROOT / "telugu/src/main/assets"

BOOKS = """Gen Genesis|Exod Exodus|Lev Leviticus|Num Numbers|Deut Deuteronomy|Josh Joshua|Judg Judges|Ruth Ruth
1Sam 1 Samuel|2Sam 2 Samuel|1Kgs 1 Kings|2Kgs 2 Kings|1Chr 1 Chronicles|2Chr 2 Chronicles|Ezra Ezra|Neh Nehemiah
Esth Esther|Job Job|Ps Psalms|Prov Proverbs|Eccl Ecclesiastes|Song Song of Solomon|Isa Isaiah|Jer Jeremiah
Lam Lamentations|Ezek Ezekiel|Dan Daniel|Hos Hosea|Joel Joel|Amos Amos|Obad Obadiah|Jonah Jonah|Mic Micah
Nah Nahum|Hab Habakkuk|Zeph Zephaniah|Hag Haggai|Zech Zechariah|Mal Malachi|Matt Matthew|Mark Mark|Luke Luke
John John|Acts Acts|Rom Romans|1Cor 1 Corinthians|2Cor 2 Corinthians|Gal Galatians|Eph Ephesians
Phil Philippians|Col Colossians|1Thess 1 Thessalonians|2Thess 2 Thessalonians|1Tim 1 Timothy|2Tim 2 Timothy
Titus Titus|Phlm Philemon|Heb Hebrews|Jas James|1Pet 1 Peter|2Pet 2 Peter|1John 1 John|2John 2 John|3John 3 John
Jude Jude|Rev Revelation"""
BOOKS = [b.strip().split(" ", 1) for b in re.split(r"[|\n]", BOOKS)]

# This edition numbers two verses with a neighbour, so references to them move.
MERGED = {("Exod", 7, 25): ("Exod", 8, 1), ("3John", 1, 15): ("3John", 1, 14)}

# The same words, in the same order, as SceneMatcher in versescroll/Scenes.kt.
SCENE_WORDS = [re.compile(r"\b(%s)\b" % w) for w in (
    r"night|stars?|moon|darkness",
    r"snow|wool|winter|frost|hail|cold",
    r"wheat|corn|grain|harvest|reap\w*|sheaves|sow|sowed|soweth|seed|bread",
    r"still|quiet|quietness|rest|peace|calm",
    r"sea|seas|waters?|waves|floods?|rivers?|ships?",
    r"shepherd|sheep|flocks?|pastures?|fields?|grass|lambs?|vines?",
    r"wilderness|desert|dry|thirst|thirsty|sand|dust",
    r"trees?|forest|cedars?|branch(es)?|roots?|leaf|leaves|fruit",
    r"mountains?|hills|rock|fortress|refuge|strength",
    r"light|sun|morning|shine|shineth|bright",
)]


def clean(text: str) -> str:
    """Tidies spacing and drops six stray footnote numbers; never touches a Telugu letter."""
    text = re.sub(r"[0-9]", "", text)
    text = re.sub(r"\s+", " ", text).strip()
    return re.sub(r" (?=[.,;:?!)])", "", text).replace("( ", "(")


def king_james(path: str) -> dict:
    """Each verse's King James words, by (book, chapter, verse)."""
    texts, here = {}, None

    def walk(node):
        nonlocal here
        tag = node.tag.rsplit("}", 1)[-1]
        if tag in ("header", "note", "title"):
            return
        if tag == "verse":
            if node.get("osisID"):
                book, chapter, verse = node.get("osisID").split()[0].split(".")[:3]
                here = (book, int(chapter), int(verse))
            elif node.get("eID"):
                here = None
        if here and node.text:
            texts[here] = texts.get(here, "") + node.text
        for child in node:
            walk(child)
            if here and child.tail:
                texts[here] = texts.get(here, "") + child.tail

    walk(ET.parse(path).getroot())
    return texts


def main(xref_path: str, kjv_path: str) -> None:
    together = json.loads((SRC / "telugu_together.json").read_text("utf-8"))
    kjv = king_james(kjv_path)

    # lines: bible.txt's; first and last: of the verses printed with each verse.
    lines, first, last, counts, index, scenes = [], [], [], [], {}, []
    for osis, name in BOOKS:
        chapters = json.loads((SRC / f"telugu/{name}.json").read_text("utf-8"))["chapters"]
        assert [int(c["chapter"]) for c in chapters] == list(range(1, len(chapters) + 1)), name
        row = []
        for c in chapters:
            chapter = int(c["chapter"])
            numbers = [int(v["verse"]) for v in c["verses"]]
            assert numbers == list(range(1, len(numbers) + 1)), (name, chapter)
            row.append(len(numbers))
            before = len(lines)
            for v in c["verses"]:
                index[osis, chapter, int(v["verse"])] = len(lines)
                first.append(len(lines))
                last.append(len(lines))
                lines.append(clean(v["text"]))
                words = kjv.get((osis, chapter, int(v["verse"])), "").lower()
                scenes.append(next((i for i, w in enumerate(SCENE_WORDS) if w.search(words)), len(SCENE_WORDS)))
            for start, end, text in together.get(name, {}).get(c["chapter"], []):
                a, b = before + start - 1, before + end - 1
                assert before <= a < b < len(lines), (name, chapter, start, end)
                lines[a] = f"{clean(text)}\t{b - a + 1}"
                scenes[a] = min(scenes[a:b + 1])
                for i in range(a, b + 1):
                    first[i], last[i] = a, b
                    if i > a:
                        lines[i] = ""
        counts.append(",".join(map(str, row)))
    for i, line in enumerate(lines):
        assert (line == "") == (first[i] != i), i
        assert not re.search(r"[A-Za-z\n]|  ", line), line

    def locate(ref):
        b, c, v = ref.split(".")
        key = (b, int(c), int(v))
        return index[MERGED.get(key, key)]

    refs = {}
    for line in Path(xref_path).read_text("utf-8").splitlines()[1:]:
        source, target, votes = line.split("\t")
        ends = [locate(r) for r in target.split("-")]
        start, end = first[ends[0]], last[max(ends)]
        source = first[locate(source)]
        if source == start:
            continue
        best = refs.setdefault(source, {})
        # Same target listed twice (merged verses): keep the stronger entry.
        if start not in best or best[start][0] < int(votes):
            best[start] = (int(votes), min(255, end - start))

    head, body = bytearray(), bytearray()
    for i in range(len(lines)):
        rows = sorted(refs.get(i, {}).items(), key=lambda r: (-r[1][0], r[0]))
        head += struct.pack(">H", len(rows))
        for target, (_, extra) in rows:
            body += struct.pack(">HB", target, extra)

    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "bible.txt").write_text("\n".join(counts + lines) + "\n", "utf-8")
    (OUT / "xrefs.bin").write_bytes(head + body)
    (OUT / "scenes.txt").write_text("".join(str(s) if s < len(SCENE_WORDS) else "." for s in scenes), "utf-8")
    print(f"{len(lines)} verses, {sum(map(len, [g for b in together.values() for g in b.values()]))} printed together, "
          f"{len(body) // 3} cross-references, {len(refs)} verses with references, "
          f"{sum(s < len(SCENE_WORDS) for s in scenes)} matched to a kind of photo")


if __name__ == "__main__":
    main(*sys.argv[1:])
