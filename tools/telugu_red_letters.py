#!/usr/bin/env python3
"""Makes telugu/src/main/assets/red_letter.txt: the verses with words of Christ in them, as the King James
OSIS file marks them (the public-domain file My Bible downloads; see KjvImporter.OSIS_KJV_URL).

    python3 tools/telugu_red_letters.py eng-kjv.osis.xml
"""
import re
import sys
from pathlib import Path

NT = {"Matt": "Matthew", "Mark": "Mark", "Luke": "Luke", "John": "John", "Acts": "Acts", "Rom": "Romans",
      "1Cor": "1 Corinthians", "2Cor": "2 Corinthians", "Gal": "Galatians", "Eph": "Ephesians",
      "Phil": "Philippians", "Col": "Colossians", "1Thess": "1 Thessalonians", "2Thess": "2 Thessalonians",
      "1Tim": "1 Timothy", "2Tim": "2 Timothy", "Titus": "Titus", "Phlm": "Philemon", "Heb": "Hebrews",
      "Jas": "James", "1Pet": "1 Peter", "2Pet": "2 Peter", "1John": "1 John", "2John": "2 John",
      "3John": "3 John", "Jude": "Jude", "Rev": "Revelation"}


def runs(numbers):
    out, numbers = [], sorted(numbers)
    for n in numbers:
        if out and out[-1][1] == n - 1:
            out[-1][1] = n
        else:
            out.append([n, n])
    return ",".join(str(a) if a == b else f"{a}-{b}" for a, b in out)


xml = Path(sys.argv[1]).read_text(encoding="utf-8")
red = {}
for m in re.finditer(r'<verse [^>]*?sID="[^"]*"[^>]*?/>(.*?)<verse [^>]*?eID=', xml, re.S):
    if 'who="Jesus"' not in re.sub(r"<note.*?</note>", "", m[1], flags=re.S):
        continue
    tag = m[0][: m[0].index("/>")]
    ids = re.search(r'osisID="([^"]*)"', tag) or re.search(r'sID="([^"]*)"', tag)
    for ref in ids[1].split():
        book, chapter, verse = ref.split(".")[:3]
        if book in NT:
            red.setdefault((list(NT).index(book), int(chapter)), set()).add(int(verse))
lines = [f"{list(NT.values())[b]} {c}:{runs(v)}" for (b, c), v in sorted(red.items())]
target = Path(__file__).parent.parent / "telugu/src/main/assets/red_letter.txt"
target.write_text("\n".join(lines) + "\n", encoding="utf-8")
print(sum(len(v) for v in red.values()), "verses in", target)
