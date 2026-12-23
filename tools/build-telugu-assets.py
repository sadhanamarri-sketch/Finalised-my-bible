#!/usr/bin/env python3
"""Builds the Telugu app's two bundled data files. Standard library only.

    python3 tools/build-telugu-assets.py cross_references.txt

cross_references.txt is the openbible.info dataset (CC-BY), the same file the
main app downloads at runtime:
https://raw.githubusercontent.com/anAgent/bible_databases/master/cross_references.txt

Output, in telugu/src/main/assets/:
  bible.txt  66 lines of comma-separated verse counts per chapter (one line per
             book), then one line per verse in canonical order.
  xrefs.bin  Big-endian. For every verse: u16 reference count. Then, for every
             reference: u16 target verse index, u8 extra verses in its range.
             References are sorted most-voted first.
"""
import json, re, struct, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app/src/main/assets/telugu"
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

# This edition merges two verses into a neighbour, so references to them move.
MERGED = {("Exod", 7, 25): ("Exod", 8, 1), ("3John", 1, 15): ("3John", 1, 14)}


def clean(text: str) -> str:
    """Removes scraping debris only; never touches a Telugu letter.

    The source has 130-odd stray Latin-1 marks (every one was reviewed) and
    about 4,000 verses with doubled spaces.
    """
    text = text.replace("(తే\u00adత్", "(తేత్")       # Psalm 119:64 heading
    text = re.sub(r" ?é|d", "", text)                 # sits inside a word
    text = re.sub("[¸\u00adn1]", " ", text)           # sits between words
    text = re.sub(r"\s+", " ", text).strip()
    return re.sub(r" (?=[.,;:?!)])", "", text).replace("( ", "(")


def main(xref_path: str) -> None:
    verses, counts, index = [], [], {}
    for osis, name in BOOKS:
        chapters = json.loads((SRC / f"{name}.json").read_text("utf-8"))["chapters"]
        assert [int(c["chapter"]) for c in chapters] == list(range(1, len(chapters) + 1)), name
        row = []
        for c in chapters:
            numbers = [int(v["verse"]) for v in c["verses"]]
            assert numbers == list(range(1, len(numbers) + 1)), (name, c["chapter"])
            row.append(len(numbers))
            for v in c["verses"]:
                text = clean(v["text"])
                assert text and not re.search(r"[A-Za-z0-9\n]", text), (name, c["chapter"], v["verse"], text)
                index[osis, int(c["chapter"]), int(v["verse"])] = len(verses)
                verses.append(text)
        counts.append(",".join(map(str, row)))

    def locate(ref):
        b, c, v = ref.split(".")
        key = (b, int(c), int(v))
        return index[MERGED.get(key, key)]

    refs = {}
    for line in Path(xref_path).read_text("utf-8").splitlines()[1:]:
        source, target, votes = line.split("\t")
        ends = [locate(r) for r in target.split("-")]
        start, extra = ends[0], max(0, min(255, ends[-1] - ends[0]))
        source = locate(source)
        if source == start:
            continue
        best = refs.setdefault(source, {})
        # Same target listed twice (merged verses): keep the stronger entry.
        if start not in best or best[start][0] < int(votes):
            best[start] = (int(votes), extra)

    head, body = bytearray(), bytearray()
    for i in range(len(verses)):
        rows = sorted(refs.get(i, {}).items(), key=lambda r: (-r[1][0], r[0]))
        head += struct.pack(">H", len(rows))
        for target, (_, extra) in rows:
            body += struct.pack(">HB", target, extra)

    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "bible.txt").write_text("\n".join(counts + verses) + "\n", "utf-8")
    (OUT / "xrefs.bin").write_bytes(head + body)
    print(f"{len(verses)} verses, {len(body) // 3} cross-references, {len(refs)} verses with references")


if __name__ == "__main__":
    main(sys.argv[1])
