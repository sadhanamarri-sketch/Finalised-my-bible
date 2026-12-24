"""Packs the Bible, and what the app shows beside it, into the app: nothing to download (backlog 76).

    python3 tools/bible/make_bible_data.py SOURCES_DIR [PACK ...]

SOURCES_DIR is where the files in SOURCES below are; any that isn't there is downloaded into it, and each
must be the very file this was last run with (its SHA-256). They aren't kept in the repository (README.md).
With PACK names, only those are made again: telugu (from telugu/) and webster (from webster1828.json) need
nothing downloaded.

Writes app/src/main/assets/bible/<PACK>.pack, for the app's Pack.kt and BibleData.kt:

    english   each chapter's verses, a line each, those with words of Jesus after a "*"; part 0, how many
              verses each chapter has, a line for each book
    telugu    the same verses in Telugu, an empty line where there's none
    greek     each New Testament chapter's words: a line with a verse's number, then a line for each of its
              words (the word, how it sounds, what it means, its Strong's number, its form; tabs between)
    hebrew    the same for the Old Testament; verse 0 is a psalm's title
    links     each chapter's cross references, in bytes (see links_part)
    strongs   the Greek and Hebrew dictionaries, 100 numbers to a part, an entry a line: its number, the
              word, how it sounds, its form, what it means in a word or two, the whole entry
    webster   Webster's 1828 dictionary, a part for each first two letters, an entry a line: the word,
              its part of speech, its meanings

A pack is cut in parts, each compressed on its own, so the app reads one without the rest. All its numbers
are big-endian:

    "PACK"
    how many parts (4 bytes)
    how many letters (4 bytes), then the letters: every character of the text, the commonest first, 2 bytes
        each. The text has the first 248 as one byte, 8 and up, and the others as two: 0 to 7, then any.
        None in a pack of bytes.
    for each part, by key: its key, its size once unpacked, where it starts in the file (4 bytes each)
    the parts, in the zlib format. The one with key -1 is the word list, the text's commonest words and
        phrases, which the others are compressed against (zlib's preset dictionary).
"""
import collections
import hashlib
import heapq
import json
import os
import re
import struct
import sys
import urllib.parse
import urllib.request
import xml.parsers.expat
import zlib
from concurrent.futures import ProcessPoolExecutor

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.join(HERE, "..", "..")
OUT = os.path.join(REPO, "app", "src", "main", "assets", "bible")

STEP = "https://raw.githubusercontent.com/STEPBible/STEPBible-Data/refs/heads/master/"
# What each file is called here: (where it's from, its SHA-256).
SOURCES = {
    "eng-kjv.osis.xml": (
        "https://raw.githubusercontent.com/seven1m/open-bibles/master/eng-kjv.osis.xml", "eeeae647fc28360ce47f9c0d5cc3b397b7fdd9913fe53dc9f44eb6deee50e253"),
    "cross_references.txt": (
        "https://raw.githubusercontent.com/anAgent/bible_databases/master/cross_references.txt", "cc4f1266eb682d50665604b0b10133196e5a97b9b5f7c1f6680d7b41f6fde68a"),
    **{name: (STEP + urllib.parse.quote(folder + "/" + name), sha) for folder, name, sha in (
        ("Translators Amalgamated OT+NT",
         "TAGNT Mat-Jhn - Translators Amalgamated Greek NT - STEPBible.org CC-BY.txt", "d4c0c820fdf9f2b450c9f96ce6103d6875028affd2e44094d753f1329ca1fd85"),
        ("Translators Amalgamated OT+NT",
         "TAGNT Act-Rev - Translators Amalgamated Greek NT - STEPBible.org CC-BY.txt", "122040eeeaeba50d6abbf67b39cacaff687211bda69b080e5d53927c830d9968"),
        ("Translators Amalgamated OT+NT",
         "TAHOT Gen-Deu - Translators Amalgamated Hebrew OT - STEPBible.org CC BY.txt", "7763ef367bb0e6e1c1a95fb9b652e1d611b2481827611433e82abbf229216d70"),
        ("Translators Amalgamated OT+NT",
         "TAHOT Jos-Est - Translators Amalgamated Hebrew OT - STEPBible.org CC BY.txt", "b79add01a8c95673e31ec3ab8ad86183d2312cd96421ddf21f3d1f74377526a7"),
        ("Translators Amalgamated OT+NT",
         "TAHOT Job-Sng - Translators Amalgamated Hebrew OT - STEPBible.org CC BY.txt", "e0416880bb78f46715bb17ce526b623c3051da0ef83f7bf83beaad350e6272e8"),
        ("Translators Amalgamated OT+NT",
         "TAHOT Isa-Mal - Translators Amalgamated Hebrew OT - STEPBible.org CC BY.txt", "d5a609f5a4b9f7757a2615e55877b07f9f6931a8afccef012c0b4bf662caf540"),
        ("Lexicons", "TBESG - Translators Brief lexicon of Extended Strongs for Greek - STEPBible.org CC BY.txt",
         "734a5b64a1152f67604bf09d32f15c0ba537151961752fcf168087b41b4d93ea"),
        ("Lexicons", "TBESH - Translators Brief lexicon of Extended Strongs for Hebrew - STEPBible.org CC BY.txt",
         "848eef2ac16753a43694897dbb9e8f266725e7cc9da4809f367ee5b990f05dbb"),
    )},
}

# The books, in Bible order: the app's names, the King James file's and the cross references', and STEPBible's.
BOOKS = [
    "Genesis", "Exodus", "Leviticus", "Numbers", "Deuteronomy", "Joshua", "Judges", "Ruth", "1 Samuel",
    "2 Samuel", "1 Kings", "2 Kings", "1 Chronicles", "2 Chronicles", "Ezra", "Nehemiah", "Esther", "Job",
    "Psalms", "Proverbs", "Ecclesiastes", "Song of Solomon", "Isaiah", "Jeremiah", "Lamentations", "Ezekiel",
    "Daniel", "Hosea", "Joel", "Amos", "Obadiah", "Jonah", "Micah", "Nahum", "Habakkuk", "Zephaniah", "Haggai",
    "Zechariah", "Malachi", "Matthew", "Mark", "Luke", "John", "Acts", "Romans", "1 Corinthians",
    "2 Corinthians", "Galatians", "Ephesians", "Philippians", "Colossians", "1 Thessalonians",
    "2 Thessalonians", "1 Timothy", "2 Timothy", "Titus", "Philemon", "Hebrews", "James", "1 Peter", "2 Peter",
    "1 John", "2 John", "3 John", "Jude", "Revelation"]
OSIS = {name: i for i, name in enumerate(
    "Gen Exod Lev Num Deut Josh Judg Ruth 1Sam 2Sam 1Kgs 2Kgs 1Chr 2Chr Ezra Neh Esth Job Ps Prov Eccl Song Isa "
    "Jer Lam Ezek Dan Hos Joel Amos Obad Jonah Mic Nah Hab Zeph Hag Zech Mal Matt Mark Luke John Acts Rom 1Cor "
    "2Cor Gal Eph Phil Col 1Thess 2Thess 1Tim 2Tim Titus Phlm Heb Jas 1Pet 2Pet 1John 2John 3John Jude Rev".split())}
STEP_BOOKS = {name: i for i, name in enumerate(
    "Gen Exo Lev Num Deu Jos Jdg Rut 1Sa 2Sa 1Ki 2Ki 1Ch 2Ch Ezr Neh Est Job Psa Pro Ecc Sng Isa Jer Lam Ezk Dan "
    "Hos Jol Amo Oba Jon Mic Nam Hab Zep Hag Zec Mal Mat Mrk Luk Jhn Act Rom 1Co 2Co Gal Eph Php Col 1Th 2Th 1Ti "
    "2Ti Tit Phm Heb Jas 1Pe 2Pe 1Jn 2Jn 3Jn Jud Rev".split())}


def chapter_key(book, chapter):
    return book * 256 + chapter


# ---- packs ----

ONE_BYTE = 248


def word_list(texts, phrases, between, encode, size=32768):
    """The commonest of the texts' phrases, each counted once a text, up to 32 KB: the best ones last, where
    it costs least to point back at them."""
    seen = collections.Counter()
    for text in texts:
        seen.update(set(phrases(text)))
    best = heapq.nlargest(60000, (((n - 1) * (len(encode(p)) - 3), p) for p, n in seen.items() if n > 5 and len(p) > 3))
    picked, room, joined = [], size, ""
    for _, phrase in best:
        if phrase in joined:
            continue
        cost = len(encode(phrase)) + len(between)
        if cost > room:
            break
        picked.append(phrase)
        joined += between + phrase
        room -= cost
    return encode(between.join(reversed(picked)))


def runs_of_words(text):
    words = text.replace("\n", " ").split(" ")
    for n in (1, 2, 3, 4, 5, 6, 8):
        for i in range(len(words) - n + 1):
            yield " ".join(words[i:i + n])


def parts_of_rows(text):
    for line in text.split("\n"):
        cells = line.split("\t")
        yield line
        if len(cells) > 1:
            for piece in (cells[1:], cells[2:], cells[-2:], cells[:2], cells[:1], cells[1:2]):
                yield "\t".join(piece)


def write_pack(name, parts, phrases=None, between=" "):
    """Writes {key: text or bytes} as a pack, reads it back, and returns its size."""
    letters, words, raw = [], b"", parts
    if phrases:
        count = collections.Counter()
        for text in parts.values():
            count.update(text)
        letters = sorted(count, key=lambda c: (-count[c], c))
        assert len(letters) <= ONE_BYTE + 8 * 256 and max(map(ord, letters)) < 0x10000
        code = {ord(c): chr(8 + i) if i < ONE_BYTE else chr((i - ONE_BYTE) // 256) + chr((i - ONE_BYTE) % 256)
                for i, c in enumerate(letters)}

        def encode(text):
            return text.translate(code).encode("latin-1")

        words = word_list(parts.values(), phrases, between, encode)
        raw = {-1: words, **{key: encode(text) for key, text in parts.items()}}
    packed = {}
    for key, data in raw.items():
        against = [words] if key != -1 and words else []
        z = zlib.compressobj(9, zlib.DEFLATED, 15, 9, zlib.Z_DEFAULT_STRATEGY, *against)
        packed[key] = z.compress(data) + z.flush()
    head = b"PACK" + struct.pack(">II", len(raw), len(letters)) + "".join(letters).encode("utf-16-be")
    at, index, body = len(head) + 12 * len(raw), b"", b""
    for key in sorted(raw):
        index += struct.pack(">iII", key, len(raw[key]), at + len(body))
        body += packed[key]
    path = os.path.join(OUT, name + ".pack")
    os.makedirs(OUT, exist_ok=True)
    with open(path, "wb") as f:
        f.write(head + index + body)
    assert read_pack(name) == parts, name
    return len(head) + len(index) + len(body), len(raw)


def read_pack(name):
    with open(os.path.join(OUT, name + ".pack"), "rb") as f:
        data = f.read()
    assert data[:4] == b"PACK"
    count, letters = struct.unpack_from(">II", data, 4)
    table = data[12:12 + 2 * letters].decode("utf-16-be")
    index = [struct.unpack_from(">iII", data, 12 + 2 * letters + 12 * i) for i in range(count)]
    ends = [start for _, _, start in index[1:]] + [len(data)]
    words, out = b"", {}
    for (key, size, start), end in zip(index, ends):
        z = zlib.decompressobj(15, words) if words else zlib.decompressobj(15)
        raw = z.decompress(data[start:end])
        assert len(raw) == size
        if key == -1:
            words = raw
        elif table:
            text, i = [], 0
            while i < size:
                b = raw[i]
                text.append(table[b - 8] if b >= 8 else table[ONE_BYTE + b * 256 + raw[i + 1]])
                i += 1 if b >= 8 else 2
            out[key] = "".join(text)
        else:
            out[key] = raw
    return out


# ---- what goes in them ----

def source(folder, name):
    url, sha = SOURCES[name]
    path = os.path.join(folder, name)
    if not os.path.exists(path):
        print("downloading", name)
        urllib.request.urlretrieve(url, path)
    with open(path, "rb") as f:
        found = hashlib.sha256(f.read()).hexdigest()
    if found != sha:
        sys.exit(f"{name} isn't the file this was last run with (SHA-256 {found}). See what changed in it, then "
                 "put its new sum in SOURCES.")
    return path


def lines_of(path):
    with open(path, encoding="utf-8") as f:
        for line in f:
            yield line.rstrip("\r\n")


def king_james(folder):
    """{(book, chapter): [(text, whether it has words of Jesus)]}, without the file's notes and the Apocrypha."""
    chapters = collections.defaultdict(dict)
    now = None                                      # the verse being read: its names, its text, words of Jesus
    notes = 0                                       # how many notes deep, inside it

    def start(tag, at):
        nonlocal now, notes
        if tag == "verse" and "sID" in at:
            now, notes = [at.get("osisID", at["sID"]).split(" "), [], False], 0
        elif tag == "verse" and "eID" in at and now:
            text = " ".join("".join(now[1]).split())
            for name in now[0] if text else []:
                book, chapter, verse = name.split(".")
                if book in OSIS:
                    chapters[OSIS[book], int(chapter)][int(verse)] = (text, now[2])
            now = None
        elif now and tag == "note":
            notes += 1
        elif now and not notes and tag == "q" and at.get("who") == "Jesus":
            now[2] = True

    def end(tag):
        nonlocal notes
        if now and notes and tag == "note":
            notes -= 1

    def words(text):
        if now and not notes:
            now[1].append(text)

    parser = xml.parsers.expat.ParserCreate()
    parser.StartElementHandler, parser.EndElementHandler, parser.CharacterDataHandler = start, end, words
    with open(source(folder, "eng-kjv.osis.xml"), "rb") as f:
        parser.ParseFile(f)
    out = {}
    for at in sorted(chapters):
        verses = chapters[at]
        assert sorted(verses) == list(range(1, len(verses) + 1)), at
        out[at] = [verses[n] for n in sorted(verses)]
    assert len(out) == 1189 and sum(map(len, out.values())) == 31102
    return out


def verse_counts():
    """How many verses each chapter has, from the English pack: {(book, chapter): verses}."""
    rows = read_pack("english")[0].split("\n")
    return {(b, c + 1): int(n) for b, row in enumerate(rows) for c, n in enumerate(row.split(" "))}


def english(folder):
    chapters = king_james(folder)
    counts = [" ".join(str(len(chapters[at])) for at in sorted(chapters) if at[0] == b) for b in range(66)]
    parts = {chapter_key(*at): "\n".join("*" * red + text for text, red in verses) for at, verses in chapters.items()}
    return {0: "\n".join(counts), **parts}, runs_of_words, " "


def telugu(_):
    parts, counts = {}, verse_counts()
    for b, name in enumerate(BOOKS):
        with open(os.path.join(HERE, "telugu", name + ".json"), encoding="utf-8") as f:
            chapters = {int(c["chapter"]): {int(v["verse"]): v["text"] for v in c["verses"]}
                        for c in json.load(f)["chapters"]}
        for c, verses in chapters.items():
            assert all(0 < v <= counts[b, c] for v in verses), (name, c)
            parts[chapter_key(b, c)] = "\n".join(verses.get(v + 1, "") for v in range(counts[b, c]))
    assert len(parts) == 1189
    return parts, runs_of_words, " "


# A word's place: book.chapter.verse, where other Bibles have it if that's elsewhere ([] the King James, () the
# Hebrew or Nestle-Aland, {} others), its number in the verse, and which Bibles' text has it.
PLACE = re.compile(r"^([0-9A-Za-z]+)\.(\d+)\.(\d+)(?:\[(\d+)\.(\d+)\]|\{[^}]*\}|\([^)]*\))?#\d+=(\S*)$")


def words_of(folder, kind, chapters_with_any, read):
    counts, chapters = verse_counts(), collections.defaultdict(lambda: collections.defaultdict(list))
    for name in SOURCES:
        if not name.startswith(kind):
            continue
        for line in lines_of(source(folder, name)):
            cells = line.split("\t")
            m = PLACE.match(cells[0].strip()) if len(cells) >= 5 else None
            row = read(m[6], cells) if m else None
            if row:
                chapter, verse = (m[4], m[5]) if m[4] else (m[2], m[3])
                chapters[STEP_BOOKS[m[1]], int(chapter)][int(verse)].append(row)
    assert len(chapters) == chapters_with_any
    parts = {}
    for at, verses in chapters.items():
        lines = []
        for v in sorted(verses):
            assert 0 <= v <= counts[at], (at, v)
            lines.append(str(v))
            for row in verses[v]:
                assert len(row) == 5 and not any(re.search(r"[\t\n]", cell) for cell in row), row
                lines.append("\t".join(row))
        parts[chapter_key(*at)] = "\n".join(lines)
    return parts, parts_of_rows, "\n"


def greek(folder):
    def read(bibles, cells):
        if not re.search("[NnKk]", bibles):         # only in manuscripts neither the King James nor Nestle-Aland has
            return None
        word = cells[1].strip()
        m = re.match(r"^(\S+)\s*\(([^)]+)\)", word)
        number, _, form = cells[3].partition("=")
        return [m[1] if m else word, m[2] if m else "", cells[4].partition("=")[2], number.strip(), form.strip()]
    return words_of(folder, "TAGNT", 260, read)


def hebrew(folder):
    def read(_, cells):
        if not cells[1].strip():                    # a word the margin says to leave out
            return None
        number = re.search(r"\{([^}]+)\}", cells[4])
        return [cells[1].strip(), cells[2].strip(), cells[3].strip(),
                number[1] if number else cells[4].strip().lstrip("{").rstrip("}"),
                cells[5].strip() if len(cells) > 5 else ""]
    return words_of(folder, "TAHOT", 929, read)


def links_part(verses):
    """{verse: [(book, chapter, verse, how many verses more, votes)]} in bytes: how many verses have any; each
    one's number and how many it has; then all their books, all their chapters, their verses, how many more
    verses, and their votes, the low byte and then the high one."""
    rows = [row for v in sorted(verses) for row in verses[v]]
    assert all(len(r) < 256 for r in verses.values())
    return bytes([len(verses)] + [n for v in sorted(verses) for n in (v, len(verses[v]))]
                 + [row[i] for i in range(4) for row in rows]
                 + [row[4] & 255 for row in rows] + [row[4] >> 8 for row in rows])


def links(folder):
    counts, chapters = verse_counts(), collections.defaultdict(lambda: collections.defaultdict(list))

    def place(text):
        book, chapter, verse = text.strip().split(".")
        return OSIS[book], int(chapter), int(verse)

    for line in list(lines_of(source(folder, "cross_references.txt")))[1:]:
        if not line:
            continue
        cells = line.split("\t")
        first, *last = map(place, cells[1].split("-"))
        book, chapter, verse = place(cells[0])
        verse = min(verse, counts[book, chapter])   # 3 John 1:15 is in the King James 1:14
        # A passage running on into the next chapter ends with its first one.
        end = last[0][2] if last and last[0][:2] == first[:2] else counts[first[:2]] if last else first[2]
        if first != (book, chapter, verse):         # not a link to the verse it's on
            assert first[2] <= end <= counts[first[:2]], line
            chapters[book, chapter][verse].append((*first, end - first[2], int(cells[2])))
    for verses in chapters.values():
        for rows in verses.values():
            rows.sort(key=lambda row: -row[4])      # most votes first, then as the file has them
    return {chapter_key(*at): links_part(verses) for at, verses in chapters.items()}, None, None


def dictionary_text(raw, credits):
    """An entry's text: its verses as ⟦where|as printed⟧, its other tags left out, whose it is on a line at the end."""
    credit = re.search(r"[\s†]*\((AS|ML)\)\s*$", raw)
    text = raw[:credit.start()] if credit else raw
    text = re.sub(r"<ref='([^']*)'>(.*?)</ref>", r"⟦\1|\2⟧", text)
    text = re.sub(r"<BR\s*/?>", "\n", text, flags=re.I)
    text = re.sub(r"<[^>]+>|_+", "", text)
    lines = [re.sub(r"[ \t]+", " ", line).strip() for line in text.split("\n")]
    if credit:
        lines.append("— " + credits.get(credit[1], credit[1]))
    return "\n".join(line for line in lines if line)


def cells_of(line):
    """A line's cells, some of them in quotes, with "" for a quote inside."""
    cells, now, quoted, i = [], "", False, 0
    while i < len(line):
        c = line[i]
        if c == '"' and quoted and line[i + 1:i + 2] == '"':
            now += c
            i += 1
        elif c == '"':
            quoted = not quoted
        elif c == "\t" and not quoted:
            cells.append(now.strip())
            now = ""
        else:
            now += c
        i += 1
    return cells + [now.strip()]


# Two words of the text have numbers the dictionary doesn't, and the number's first entry, which the app then shows, is
# another word: the "city" of Isaiah 60:14 (the first is "excitement"), and Simeon's town Rimmon (the first is a god).
SAME_WORD = {"H5892I": "H5892B", "H7417I": "H7417G"}


def strongs(folder):
    entries = {}
    for kind, letter, credits in (
            ("TBESG", "G", {"AS": "Abbott-Smith's Manual Greek Lexicon of the New Testament",
                            "ML": "Liddell & Scott's Abridged (Middle) Greek Lexicon"}),
            ("TBESH", "H", {})):
        started = False
        for line in lines_of(source(folder, next(name for name in SOURCES if name.startswith(kind)))):
            if not line.strip() or line.strip().startswith("#"):
                continue
            if not started:                         # the line naming the columns
                started = "Strong" in line
                continue
            cells = cells_of(line) + [""]
            number = re.match(r"[GH]\d+[A-Za-z]*", cells[0])
            if len(cells) < 8 or not number or number[0][0] != letter:
                continue
            # (A name more than twenty people have goes on after Z with small letters: H2148v is the prophet Zechariah.)
            own = (re.match(r"[GH]\d+[A-Za-z]*", cells[1]) or number)[0]
            assert own not in entries and own[0] == letter and re.fullmatch(r"[GH]\d{4,5}[A-Za-z]?", own), own
            entries[own] = [own, *cells[3:6], dictionary_text(cells[6], credits), dictionary_text(cells[7], credits)]
    for number, own in SAME_WORD.items():
        assert number not in entries, number
        entries[number] = [number, *entries[own][1:]]
    parts = collections.defaultdict(list)
    for own in sorted(entries):
        assert not any(re.search(r"[\t\r]", cell) for cell in entries[own]), own
        key = int(re.sub(r"\D", "", own)) // 100 + (1000 if own[0] == "H" else 0)
        parts[key].append("\t".join(entries[own]).replace("\n", "\r"))
    return {key: "\n".join(rows) for key, rows in parts.items()}, runs_of_words, " "


def webster(_):
    with open(os.path.join(HERE, "webster1828.json"), encoding="utf-8") as f:
        entries = json.load(f)
    parts = collections.defaultdict(list)
    for word in sorted(entries):
        meanings = [m.strip() for m in entries[word].get("d", []) if m.strip()]
        # The app looks a tapped word up by its letters alone, so it couldn't find "able-bodied".
        if meanings and re.fullmatch("[a-z]+", word):
            assert not any(re.search(r"[\t\n]", m) for m in meanings), word
            key = (ord(word[0]) - 97) * 27 + (ord(word[1]) - 96 if len(word) > 1 else 0)
            parts[key].append("\t".join([word, entries[word].get("p", "").strip(), *meanings]))
    return {key: "\n".join(rows) for key, rows in parts.items()}, runs_of_words, " "


MAKERS = {f.__name__: f for f in (english, telugu, greek, hebrew, links, strongs, webster)}


def make(name, folder):
    parts, phrases, between = MAKERS[name](folder)
    size, count = write_pack(name, parts, phrases, between)
    return f"{name:8} {size:>9,} bytes in {count} parts"


if __name__ == "__main__":
    folder, names = sys.argv[1], sys.argv[2:] or list(MAKERS)
    if "english" in names:                          # first: the others count its verses
        print(make("english", folder))
        names.remove("english")
    with ProcessPoolExecutor() as pool:
        for done in pool.map(make, names, [folder] * len(names)):
            print(done, flush=True)
