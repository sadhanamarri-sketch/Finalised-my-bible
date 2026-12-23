#!/usr/bin/env python3
"""Makes telugu/src/main/assets/scene_kinds.txt: which kind of photo each verse's words ask for on its Verse
Scroll card. SceneMatcher finds it from the King James's words, which the Telugu app hasn't got; so it's
worked out here with the same patterns, read from Scenes.kt, from the public-domain King James OSIS file.

    python3 tools/telugu_scene_kinds.py eng-kjv.osis.xml

A line a chapter: "Genesis 1:" then a mark a verse, "." for none, else the place in SceneMatcher's list (0-9).
Run it again if that list changes.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).parent.parent
IDS = ("Gen Exod Lev Num Deut Josh Judg Ruth 1Sam 2Sam 1Kgs 2Kgs 1Chr 2Chr Ezra Neh Esth Job Ps Prov Eccl Song Isa Jer "
       "Lam Ezek Dan Hos Joel Amos Obad Jonah Mic Nah Hab Zeph Hag Zech Mal Matt Mark Luke John Acts Rom 1Cor 2Cor Gal "
       "Eph Phil Col 1Thess 2Thess 1Tim 2Tim Titus Phlm Heb Jas 1Pet 2Pet 1John 2John 3John Jude Rev").split()


def bible_books():
    kt = (ROOT / "app/src/main/java/com/example/mybible").rglob("*.kt")
    for f in kt:
        m = re.search(r"val BIBLE_BOOKS[^=]*= listOf\((.*?)\n\)", f.read_text(encoding="utf-8"), re.S)
        if m:
            return re.findall(r'"([^"]+)"', m[1])
    raise SystemExit("BIBLE_BOOKS not found")


def verses(path):
    """(OSIS book, chapter, verse) -> its King James words."""
    xml = Path(path).read_text(encoding="utf-8")
    out = {}
    for m in re.finditer(r'<verse ([^>]*?sID="[^"]*"[^>]*?)/>(.*?)<verse [^>]*?eID=', xml, re.S):
        ids = re.search(r'osisID="([^"]*)"', m[1]) or re.search(r'sID="([^"]*)"', m[1])
        text = re.sub(r"<[^>]+>", "", re.sub(r"<note.*?</note>|<title.*?</title>", "", m[2], flags=re.S))
        for ref in ids[1].split():
            book, chapter, verse = ref.split(".")[:3]
            if book in IDS:  # Not the Apocrypha, which the file has too.
                out[book, int(chapter), int(verse)] = " ".join(text.split())
    return out


if __name__ == "__main__":
    kt = (ROOT / "app/src/main/java/com/example/mybible/versescroll/Scenes.kt").read_text(encoding="utf-8")
    patterns = [re.compile(p.replace("\\\\", "\\")) for p in re.findall(r'setOf\("\w+"\) to Regex\("(.*?)"\)', kt)]
    assert len(patterns) == 10, len(patterns)
    names = dict(zip(IDS, bible_books(), strict=True))
    chapters = {}
    for (book, chapter, verse), text in verses(sys.argv[1]).items():
        kind = next((str(i) for i, p in enumerate(patterns) if p.search(text.lower())), ".")
        chapters.setdefault((IDS.index(book), chapter), {})[verse] = kind
    lines = [f"{names[IDS[b]]} {c}:" + "".join(v.get(n, ".") for n in range(1, max(v) + 1)) for (b, c), v in sorted(chapters.items())]
    target = ROOT / "telugu/src/main/assets/scene_kinds.txt"
    target.write_text("\n".join(lines) + "\n", encoding="utf-8")
    marked = sum(ch.isdigit() for l in lines for ch in l.split(":")[1])
    print(len(lines), "chapters,", sum(len(v) for v in chapters.values()), "verses,", marked, "with a kind")
