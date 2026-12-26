#!/usr/bin/env python3
"""Makes telugu/src/main/assets/cross_references.bin: the cross references the Telugu app carries, so they're there
from its first opening, with no internet. They're openbible.info's (CC BY), the file My Bible downloads
(see CrossReferenceImporter.kt):

    python3 tools/telugu_cross_references.py cross_references.txt

BundledCrossReferences.kt reads it, and says how it's laid out. Run it again if the Telugu text's verses change.
"""
import json
import struct
import sys
from pathlib import Path

from telugu_scene_kinds import IDS, ROOT, bible_books

# Numbered in the Telugu with the verse beside it, which has its words.
MOVED = {("Exod", 7, 25): ("Exod", 8, 1), ("3John", 1, 15): ("3John", 1, 14)}


def main(source):
    chapters = []  # Each book's chapters, by how many verses they have.
    for book in bible_books():
        text = json.loads((ROOT / f"app/src/main/assets/telugu/{book}.json").read_text(encoding="utf-8"))
        chapters.append([len(c["verses"]) for c in text["chapters"]])
    place, last = {}, {}  # Each verse's place in the Bible, from 0, and that of its chapter's last verse.
    for book, counts in zip(IDS, chapters, strict=True):
        for chapter, count in enumerate(counts, 1):
            for verse in range(1, count + 1):
                place[book, chapter, verse] = len(place)
            last[book, chapter] = len(place) - 1

    def ref(text):
        book, chapter, verse = text.split(".")
        return MOVED.get((book, int(chapter), int(verse)), (book, int(chapter), int(verse)))

    links = [[] for _ in place]
    for line in Path(source).read_text(encoding="utf-8").splitlines()[1:]:
        start, to, votes = line.split("\t")
        ends = [ref(end) for end in to.split("-")]
        if ref(start) == ends[0]:
            continue  # A verse's link to the passage it begins.
        first = place[ends[0]]
        # A passage running on into the next chapter is kept to its first, as the app names no other.
        more = min(place[ends[-1]], last[ends[0][:2]]) - first
        links[place[ref(start)]].append((first, more, int(votes)))

    # The strongest first; those as strong as each other in the list's own order.
    rows = [row for verse in links for row in sorted(verse, key=lambda link: -link[2])]
    assert all(len({first for first, _, _ in verse}) == len(verse) for verse in links), "a verse linked to twice"
    target = ROOT / "telugu/src/main/assets/cross_references.bin"
    target.write_bytes(
        bytes(len(counts) for counts in chapters)
        + bytes(count for counts in chapters for count in counts)
        + bytes(len(verse) for verse in links)
        + struct.pack(f">{len(rows)}H", *(first for first, _, _ in rows))
        + bytes(more for _, more, _ in rows)
        + struct.pack(f">{len(rows)}H", *(votes for _, _, votes in rows))
    )
    print(len(rows), "links from", sum(1 for verse in links if verse), "of", len(place), "verses,", target.stat().st_size, "bytes")


if __name__ == "__main__":
    main(sys.argv[1])
