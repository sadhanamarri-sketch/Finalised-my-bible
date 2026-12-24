"""Verse timings for a King James recording made one file a book, or a few books together: the 36 M4As
of the KJV audiobook with read-along text (New_english.zip, 15 Nov 2026). Each file opens with the
book's title, each chapter with its book's name and number ("Isaiah, chapter forty-nine"; "Psalm
twenty-five", and for most psalms then a short title of the reader's own), and its pauses are
digital silence.

The file's first chapter is found where its heading is heard (pocketsphinx's keyword spotting).
John is read another way: with no "Chapter two", and music between chapters, faded in under the
last verse of one and out under the first of the next (UNREAD). There espeak reads no headings, a few
seconds of quiet stand for the music, a chapter starts where its first verse does, and the first
chapter is found where its first words are heard.
From there its chapters are matched to it a block at a time, about ten minutes of them by their
text's length and the one after that, as timing.py's time_group does: espeak reads the headings and
verses at the narrator's pace and a little slower and faster, matched to the recording by sound, the
starts on pauses, the readings voting; then refine.py chooses among nearby pauses. A block's chapters
but the last are kept, and the next block starts at that last one's heading, as the match found it.
Each heading is then put on the narrator's pattern nearest it (a pause, "Chapter two", a pause), or
where the narrator's long pause before a heading ends (about 3 s), never before the last verse of the
chapter before has started; where those two disagree, the one that speech recognition hears "Chapter
two" just after. A later book's first chapter in a file starts with the book's title: where the
pause before that ends, back from where speech recognition hears "Chapter one" (in a book of one
chapter, its verse 1's first words). A psalm's verse 1 starts after its title, where the pause after
that ends (titled_first). After refine, a start beside a short word alone between two pauses moves to the
longer pause (refine.short_words: "So | Naomi returned").
A chapter's last verse ends at the pause before the next heading, or before the next book's title,
or, for the last in a file, before its closing music.

usage: run_kjv_books.py <eng-kjv.osis.xml> <recordings folder> <results dir> <workers> [file name ...]
  Needs NumPy and pocketsphinx in the Python that runs it, ffmpeg and espeak-ng (as the rest of
  tools/audio_timing). Results are kept a file at a time, so a run that stops can be started again.
  Each file's matching is kept too, in <results dir>/match/: delete a file's result alone to run what
  comes after the matching again, and its matching as well after changing how matching is done.
"""
import sys, os, re, json, html
from multiprocessing import Pool
import numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from timing import decode, envelope, quiet_stretches, digital_silences, time_group, synth, SR, KEEP_GAP
from refine import refine, heading_factor, short_words

BOOKS = ["Genesis", "Exodus", "Leviticus", "Numbers", "Deuteronomy", "Joshua", "Judges", "Ruth", "1 Samuel", "2 Samuel",
         "1 Kings", "2 Kings", "1 Chronicles", "2 Chronicles", "Ezra", "Nehemiah", "Esther", "Job", "Psalms", "Proverbs",
         "Ecclesiastes", "Song of Solomon", "Isaiah", "Jeremiah", "Lamentations", "Ezekiel", "Daniel", "Hosea", "Joel", "Amos",
         "Obadiah", "Jonah", "Micah", "Nahum", "Habakkuk", "Zephaniah", "Haggai", "Zechariah", "Malachi", "Matthew", "Mark",
         "Luke", "John", "Acts", "Romans", "1 Corinthians", "2 Corinthians", "Galatians", "Ephesians", "Philippians",
         "Colossians", "1 Thessalonians", "2 Thessalonians", "1 Timothy", "2 Timothy", "Titus", "Philemon", "Hebrews", "James",
         "1 Peter", "2 Peter", "1 John", "2 John", "3 John", "Jude", "Revelation"]
OSIS = ["Gen", "Exod", "Lev", "Num", "Deut", "Josh", "Judg", "Ruth", "1Sam", "2Sam", "1Kgs", "2Kgs", "1Chr", "2Chr", "Ezra",
        "Neh", "Esth", "Job", "Ps", "Prov", "Eccl", "Song", "Isa", "Jer", "Lam", "Ezek", "Dan", "Hos", "Joel", "Amos", "Obad",
        "Jonah", "Mic", "Nah", "Hab", "Zeph", "Hag", "Zech", "Mal", "Matt", "Mark", "Luke", "John", "Acts", "Rom", "1Cor",
        "2Cor", "Gal", "Eph", "Phil", "Col", "1Thess", "2Thess", "1Tim", "2Tim", "Titus", "Phlm", "Heb", "Jas", "1Pet", "2Pet",
        "1John", "2John", "3John", "Jude", "Rev"]
# The files with several books in them, by words in their names.
TOGETHER = [("MINOR PROPHETS", "Hosea", "Malachi"), ("EPISTLES OF PAUL", "Romans", "Hebrews"), ("JAMES - JUDE", "James", "Jude")]
MUSIC = 8.0                # seconds without the narrator's digital silence: closing music
UNREAD = {"John"}          # books read with no "Chapter two", music between chapters
TITLED = {"Psalms"}        # each chapter's heading followed by a title of the reading's own, then verse 1
INTERLUDE = 4.0            # seconds of quiet that stand for that music in espeak's reading
BLOCK = 10 * 60            # seconds of chapters matched together, by their text's length
HEADING_PAUSES = (2.5, 1.7)  # the narrator's pauses before "Chapter two" and after it, about
SILENCE = 1e-3             # quieter than this (RMS, -60 dB) is a pause: the narrator's are digital silence
LONG_PAUSE = 2.4           # seconds: the narrator's pause before a heading is about 3 (inside verses, hardly ever)
LONG_REACH = 12.0          # seconds from where the match put a heading to look for that pause
HEADING_PAUSE = 1.7        # seconds: as long as the narrator's shortest pauses before a heading (inside verses, rarely)
NAME_PAUSE = 1.1           # seconds: a pause between a book's name and "chapter two" is about 0.9 (after "chapter two", 1.2 and more)
NUMBER_LONG = 1.2          # seconds: "chapter two" said alone takes 0.6 to 0.8
TITLE_PAUSE = 1.5          # seconds: the narrator's pause before a book's title, after the book before (2 to 3.3)
TITLE_REACH = 6.5          # seconds before "Chapter one" to look for it (a title and the pause after it: 4.7 at most)


def kjv_text(osis_path):
    """From the app's KJV (see tools/bible): {(book, chapter): [verse text]}; {(book, chapter): the psalm's
    title} ("A Psalm of David, when he fled from Absalom his son.", said before its first verse);
    {book: its title} ("The Book of Ruth"). Psalm 119's letters ("BETH.") go before the verse they head."""
    raw = open(osis_path, encoding="utf-8").read()
    raw = re.sub(r"<note\b.*?</note>", "", raw, flags=re.S)

    def plain(t):
        return html.unescape(re.sub(r"\s+", " ", re.sub(r"<[^>]+>", "", t))).strip()

    text, psalm_titles, titles, pending = {}, {}, {}, None
    for m in re.finditer(r'<div type="book" osisID="([^"]+)"[^>]*>\s*<title type="main"[^>]*>(.*?)</title>', raw, re.S):
        if m.group(1) in OSIS:
            titles[BOOKS[OSIS.index(m.group(1))]] = plain(m.group(2))
    for m in re.finditer(r'<title type="psalm"[^>]*>(.*?)</title>'
                         r'|<verse osisID="([^"]+)" sID="([^"]+)"[^>]*/>(.*?)<verse eID="\3"\s*/>', raw, re.S):
        if m.group(1) is not None:
            pending = plain(m.group(1))
            continue
        book, chapter, verse = m.group(2).split()[0].split(".")
        if book not in OSIS:
            pending = None
            continue
        key, words = (BOOKS[OSIS.index(book)], int(chapter)), plain(m.group(4))
        if pending:
            if verse == "1": psalm_titles[key] = pending
            else: words = pending + " " + words
            pending = None
        text.setdefault(key, []).append(words)
    return text, psalm_titles, titles


def books_of(name):
    """The books a file holds, from its name: "21 - THE MINOR PROPHETS (KJV) Hosea - Malachi …" all
    twelve, "12 - 1 KINGS 📜 King Solomon's Rise And Fall …" 1 Kings."""
    upper = name.upper()
    for words, first, last in TOGETHER:
        if words in upper:
            return BOOKS[BOOKS.index(first):BOOKS.index(last) + 1]
    found = [b for b in BOOKS if re.search(r"(?<![\w])" + re.escape(b.upper()) + r"(?![\w])", upper)]
    # The longest name: "Lamentations" before "Jeremiah" (in "Jeremiah's Poetic Mourning").
    return [max(found, key=len)] if found else []


ONES = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split()
TENS = "_ _ twenty thirty forty fifty sixty seventy eighty ninety".split()


def spoken(n):
    """119 as said: ["one hundred and nineteen", "one hundred nineteen"]."""
    def under_100(k):
        return ONES[k] if k < 20 else TENS[k // 10] + ("" if k % 10 == 0 else " " + ONES[k % 10])
    if n < 100:
        return [under_100(n)]
    rest = n % 100
    if rest == 0:
        return [ONES[n // 100] + " hundred"]
    return [f"{ONES[n // 100]} hundred and {under_100(rest)}", f"{ONES[n // 100]} hundred {under_100(rest)}"]


def heading(book, chapter):
    word = "psalm" if book == "Psalms" else "chapter"
    return [f"{word} {s}" for s in spoken(chapter)]


def spot(x, a, b, phrases):
    """Where in x (seconds a to b) one of [phrases] is heard best, by pocketsphinx's keyword spotting."""
    from pocketsphinx import Decoder
    a, b = max(0.0, a), min(len(x) / SR, b)
    if b - a < 1: return None
    pcm = (np.clip(x[int(a * SR):int(b * SR)], -1, 1) * 32767).astype(np.int16).tobytes()
    best = None
    for phrase in phrases:
        decoder = Decoder(samprate=16000, keyphrase=phrase, kws_threshold=1e-30)
        decoder.start_utt(); decoder.process_raw(pcm, full_utt=True); decoder.end_utt()
        for seg in decoder.seg() or []:
            if best is None or seg.prob > best[1]: best = (a + seg.start_frame / 100, seg.prob)
    return best[0] if best else None


def first_words(text, most=4):
    """A verse's first words, up to [most], as far as pocketsphinx's dictionary has them."""
    from pocketsphinx import Decoder
    known = Decoder(samprate=16000, logfn=os.devnull)
    out = []
    for w in re.sub(r"[^A-Za-z' ]", " ", text).lower().split():
        w = w.strip("'")
        if not w: continue
        if known.lookup_word(w) is None: break
        out.append(w)
        if len(out) == most: break
    return " ".join(out)


def pause_before(quiet, t, within=0.6):
    """The quiet stretch that ends where speech starts at t (the one ending nearest it, within [within])."""
    near = [(a, b) for a, b in quiet if abs(b - t) <= within]
    return min(near, key=lambda p: abs(p[1] - t)) if near else None


def job(args):
    try:
        return timed(*args)
    except Exception as e:  # one file's trouble doesn't stop the others; it's run again next time
        return args[2], f"failed: {type(e).__name__}: {e}"


def timed(path, chapters, out):
    """[chapters]: (book, chapter, [verse text], what's said before its first verse), in the file's order."""
    if os.path.exists(out): return out, 'kept'
    x = decode(path)
    duration = len(x) / SR
    quiet = quiet_stretches(envelope(x))
    silences = digital_silences(x, -70.0, 0.05)
    n = len(chapters)
    letters = [sum(len(re.sub(r"\s+", "", t)) for t in ch[2]) for ch in chapters]
    rate = duration / max(1, sum(letters))       # seconds a letter, until blocks matched say better
    # The first block starts near where the first chapter's heading is heard (or its first words).
    if chapters[0][3] is None:
        first = spot(x, 0, min(duration, 420), [" ".join(re.sub(r"[^\w\s]", "", chapters[0][2][0]).lower().split()[:4])])
        t0, free = (max(0.0, first - 8.0), 16.0) if first is not None else (0.0, min(duration, 420.0))
    else:
        first = spot(x, 0, min(duration, 420), heading(chapters[0][0], chapters[0][1]))
        t0, free = (max(0.0, first - 1.0), 2.0) if first is not None else (0.0, min(duration, 420.0))
    found, blocks, i, matched_end = {}, [], 0, None
    # the matching, kept so that what follows it can be run again without it
    match = os.path.join(os.path.dirname(out), "match", os.path.basename(out))
    if os.path.exists(match):
        kept = json.load(open(match))
        found = {int(k): tuple(v) for k, v in kept["found"].items()}
        blocks, matched_end, i = kept["blocks"], kept["matched_end"], n
    while i < n:
        j = i
        while j + 1 < n and rate * sum(letters[i:j + 2]) < BLOCK: j += 1
        last = min(j + 1, n - 1)
        final = last == n - 1
        expected = rate * sum(letters[i:last + 1])
        t1 = duration if final else min(duration, t0 + free + 1.25 * expected + 45.0)
        if t1 - t0 < 5: raise ValueError(f"no recording left for {chapters[i][0]} {chapters[i][1]}")
        q = [(qa, qb) for qa, qb in quiet if qa >= t0 - 0.5 and qb <= t1 + 0.5]
        texts = [[chapters[k][3]] + chapters[k][2] for k in range(i, last + 1)]
        groups = time_group(x[int(t0 * SR):int(t1 * SR)], texts, "en-us", q, offset=t0, begin_s=free, expected=expected,
                            heading_pauses=HEADING_PAUSES, silence=SILENCE, interlude=INTERLUDE)
        upto = last if final else j
        for k in range(i, upto + 1):
            ga, _, verses, m = groups[k - i]
            found[k] = (ga, [v[0] for v in verses], m, len(blocks))
        m0 = groups[0][3]
        blocks.append({"from": f"{chapters[i][0]} {chapters[i][1]}", "to": f"{chapters[upto][0]} {chapters[upto][1]}",
                       "window": [round(t0, 2), round(t1, 2)], "cost": m0["cost"], "edge": m0["edge"]})
        if final:
            matched_end = groups[-1][1]   # where the match ended: the reading's end, under any closing music
            break
        anchor = groups[j + 1 - i][3]["heading"]
        rate = 0.5 * rate + 0.5 * (anchor - m0["heading"]) / max(1, sum(letters[i:j + 1]))
        t0, free = max(t0 + 1.0, anchor - 8.0), 16.0
        i = j + 1
    if not os.path.exists(match):
        os.makedirs(os.path.dirname(match), exist_ok=True)
        with open(match + ".tmp", "w") as f:
            json.dump({"found": found, "blocks": blocks, "matched_end": matched_end}, f,
                      default=lambda o: o.tolist() if hasattr(o, "tolist") else float(o))
        os.replace(match + ".tmp", match)
    # The narrator's heading near where the matching put it: chapter starts there and, after a plain
    # "Chapter two", verse 1 where the pause after it ends.
    verse_one = {}
    for k in range(n):
        if chapters[k][3] is None: continue
        matched, raw = found[k][2]["heading"], found[k][1]
        # Not before the last verse of the chapter before has started, and a second of it (a block's
        # first chapter is matched apart from the one before it, and can be put inside it).
        lo = found[k - 1][1][-1] + 1.0 if k > 0 else 0.0
        t = max(matched, lo)
        within = k > 0 and chapters[k][0] == chapters[k - 1][0]   # no book's title before it
        island = heading_island([(a, b) for a, b in quiet if b - 0.08 > lo], t)
        if island is None:   # no pattern (a psalm's title after its heading), but a pause where the match put it
            near = [b - 0.08 for a, b in quiet if b - a >= 1.2 and b - 0.08 > lo and t - 0.3 <= b <= t + 0.4]
            if near: island = (round(min(near, key=lambda e: abs(e - t)), 2), None)
        if within:
            # Where the narrator's long pause before a heading ends, about 3 s, longer than most inside
            # verses; the nearest within LONG_REACH, before verse 2 as matched (verse 1 can be matched
            # early with its heading).
            ends = [b - 0.08 for a, b in quiet if b - a >= LONG_PAUSE and b - 0.08 > lo and abs(b - 0.08 - t) <= LONG_REACH
                    and b - 0.08 < (raw[1] if len(raw) > 1 else raw[0] + LONG_REACH)]
            if ends:
                h = min(ends, key=lambda e: abs(e - t))
                after_long = heading_island(quiet, h, reach=0.1) or (round(h, 2), None)
                if island is None:
                    island = after_long
                elif abs(island[0] - h) > 0.3:
                    island = settle(x, quiet, chapters[k], island, after_long)
        elif k > 0:
            # A later book's first chapter starts with the book's title ("The Second Epistle of Paul the
            # Apostle to the Corinthians", with short pauses inside), then a pause and "Chapter one" (in
            # a book of one chapter, verse 1): where speech recognition hears that, back to where the
            # last pause of TITLE_PAUSE or more before it ends, within TITLE_REACH.
            if any(c[0] == chapters[k][0] and c[1] == 2 for c in chapters):
                phrases = heading(chapters[k][0], chapters[k][1])
            else:
                words = first_words(chapters[k][2][0])
                phrases = [words] if len(words.split()) >= 3 else []
            c1 = spot(x, t - 8.0, t + 14.0, phrases) if phrases else None
            p1 = pause_before(quiet, c1, within=0.4) if c1 is not None else None
            if p1 is not None:
                before = [b for a, b in quiet if b - a >= TITLE_PAUSE and b - 0.08 > lo and c1 - TITLE_REACH <= b <= p1[0]]
                if before: island = (round(before[-1] - 0.08, 2), None)
        else:
            # The file's first chapter: where speech recognition hears "Chapter one" ("Psalm one"), after
            # the book's title and the reading's opening words; verse 1 after the next pause.
            c1 = spot(x, t - 8.0, t + 14.0, heading(chapters[k][0], chapters[k][1]))
            p1 = pause_before(quiet, c1, within=0.4) if c1 is not None else None
            if p1 is not None:
                after = [b for a, b in quiet if a > c1 + 0.2 and b - a >= 0.9]
                island = (round(p1[1] - 0.08, 2), round(after[0] - 0.08, 2) if after else None)
        if island is None:
            if t == matched: continue
            island = (round(t, 2), None)
        a, raw_starts, m, block = found[k]
        found[k] = (island[0] - 0.15, raw_starts, dict(m, heading=island[0]), block)
        plain = chapters[k][3].count(".") == 1   # just "Chapter two.": no book's title, no psalm's
        if plain and island[1] is not None and (len(raw_starts) < 2 or island[1] < raw_starts[1] - 0.3):
            verse_one[k] = island[1]
    # How long the narrator takes over a heading and the pause after it, against espeak, so that verse 1
    # isn't put on a pause inside one ("Chapter … three", a psalm's title): refine's guard.
    read = [k for k in range(n) if chapters[k][3] is not None]
    said_len = [0.0] * n
    if read:
        # as said: a book of one chapter's title has no "Chapter one" after it
        one = {b for b, c, _, _ in chapters if c == 1} - {b for b, c, _, _ in chapters if c == 2}
        heads = [chapters[k][3].replace(" Chapter One.", "") if chapters[k][0] in one else chapters[k][3] for k in read]
        syn, offsets, ssr = synth(heads, "en-us", 175)
        for k, l in zip(read, np.diff(np.append(offsets, len(syn) / ssr)) - KEEP_GAP): said_len[k] = float(l)
    gaps = [found[k][1][0] - found[k][2]["heading"] for k in range(n)]
    plain = [k for k in read if k == 0 or chapters[k][0] == chapters[k - 1][0]]   # no book's title
    factor = heading_factor([gaps[k] for k in plain], [said_len[k] for k in plain], 2.5)
    result = {"file": os.path.basename(path), "duration": round(duration, 2), "heading_factor": round(factor, 3),
              "blocks": blocks, "chapters": {}}
    for k, (book, c, verses, _) in enumerate(chapters):
        a, raw_starts, m, block = found[k]
        b = found[k + 1][0] if k + 1 < n else duration
        q = [(qa, qb) for qa, qb in quiet if qa >= a - 0.5 and qb <= b + 0.5]
        unsure = set(u - 1 for u in m["unsure"])
        # the file's last verse ends before any closing music, not where the file does
        last_end = b if k + 1 < n else narration_end(silences, raw_starts[-1], duration, matched_end)
        head = (m["heading"], factor * said_len[k]) if chapters[k][3] is not None else None
        starts = refine(raw_starts, unsure, [len(re.sub(r"\s+", "", t)) for t in verses], q, last_end,
                        head=head, votes=m["votes"])
        if k in verse_one:
            starts[0] = verse_one[k]
            unsure.discard(0)
        if book in TITLED and chapters[k][3] is not None and len(starts) > 1:
            # after the psalm's title, and past a lone short word ("Aleph") after that
            first = titled_first(q, m["heading"], raw_starts[1])
            if first is not None:
                first = short_words([m["heading"], first, starts[1]], q)[0][1]
                if first < starts[1] - 0.3:
                    starts[0] = first
                    unsure.discard(0)
        starts, alone = short_words(starts, q)
        ends = []
        for v, st in enumerate(starts):
            if v + 1 < len(starts):
                nxt = starts[v + 1]
                before = [p_ for p_, e_ in q if e_ - 0.1 <= nxt + 0.001 and e_ >= nxt - 0.1]
                ends.append(before[0] + 0.05 if before and before[0] + 0.05 > st else nxt - 0.02)
                continue
            end = b
            if k + 1 < n:
                # to the pause before the next heading (or before the next book's title, said with it)
                p = pause_before(q, b + 0.15)
                if p: end = p[0] + 0.05
            else:
                end = narration_end(silences, st, duration, matched_end)
                unsure.add(v)
            ends.append(max(min(end, b), st + 0.3))   # by the time the next heading starts
        result["chapters"][f"{book} {c}"] = {
            "start": round(a, 2), "end": round(b, 2),
            "verses": [[round(float(st), 2), round(float(e), 2)] for st, e in zip(starts, ends)],
            "unsure": sorted(int(u) + 1 for u in unsure), "corr": m["corr"], "block": block,
            # for checking: each verse's start as the matching put it, before refine chose among the pauses,
            # and how far apart the three readings put it
            "matched": [round(float(t), 2) for t in raw_starts],
            "spread": [round(max(v) - min(v), 2) for v in m["votes"]], "short_word": alone}
    with open(out + ".tmp", "w") as f: json.dump(result, f)
    os.replace(out + ".tmp", out)
    fits = [ch["corr"] for ch in result["chapters"].values() if ch["corr"] is not None]
    return out, (f"{n} chapters in {len(blocks)} blocks, length fit median {np.median(fits):.3f}, "
                 f"under 0.8: {sum(1 for f in fits if f < 0.8)}, block cost {max(bl['cost'] for bl in blocks):.2f} at most")


def heading_island(quiet, t, reach=6.0, before=1.2, after=0.9, longest=2.8):
    """The narrator's heading near [t]: speech of no more than [longest] seconds between a pause of at
    least [before] seconds and one of at least [after] (2.5 s, "Chapter two", 2 s, verse 1), the one
    starting nearest [t], within [reach]. Returns (where it starts, where the speech after it starts),
    or None (some files have music between chapters instead). Where the narrator pauses a moment after
    the book's name ("Joshua | chapter two", under NAME_PAUSE), the speech after is verse 1's past the
    chapter's number (no more than NUMBER_LONG seconds of it) and the pause after that."""
    longs = [(a, b) for a, b in quiet if b - a >= min(before, after)]
    best = None
    for i, ((a1, b1), (a2, b2)) in enumerate(zip(longs, longs[1:])):
        if b1 - a1 >= before and b2 - a2 >= after and 0.4 <= a2 - b1 <= longest and abs(b1 - t) <= reach:
            if best is None or abs(b1 - t) < abs(best[0] - t):
                best = (b1, b2)
                if b2 - a2 < NAME_PAUSE and i + 2 < len(longs) and longs[i + 2][0] - b2 <= NUMBER_LONG:
                    best = (b1, longs[i + 2][1])
    return (round(best[0] - 0.08, 2), round(best[1] - 0.08, 2)) if best else None


def settle(x, quiet, chapter, island, after_long):
    """Two places for a chapter's heading that disagree, the narrator's pattern nearest where the match
    put it and the nearest long pause: the one that speech recognition hears "Chapter N" ("Psalm N")
    just after (the book's name comes first: "Isaiah, chapter forty-nine"). Where it hears it after
    neither, the pattern if the pause before it is as long as a heading's (HEADING_PAUSE), else the
    long pause."""
    a, b = sorted((island[0], after_long[0]))
    heard = spot(x, a - 1.0, b + 4.0, heading(chapter[0], chapter[1]))
    if heard is not None:
        fits = [c for c in (island, after_long) if -0.2 <= heard - c[0] <= 2.5]
        if fits: return min(fits, key=lambda c: heard - c[0])
    before = max([q2 - q1 for q1, q2 in quiet if abs(q2 - 0.08 - island[0]) < 0.02] or [0.0])
    return island if before >= HEADING_PAUSE else after_long


def titled_first(quiet, h, raw2, pause=0.7, title_pause=0.95, title=4.0):
    """Where verse 1 starts in a psalm read as "Psalm two", a pause, a title of the reading's own ("The
    reign of the LORD's anointed"), a pause, verse 1, the heading at [h] and verse 2 matched at [raw2]:
    where the second pause of [pause] s or more after the heading ends, if it's a pause of [title_pause]
    s or more after no more than [title] s of speech, a title; else (the title said straight after
    "Psalm two", or none) where the first one ends. None without one."""
    ps = [(a, b) for a, b in quiet if b > h + 0.5 and b - a >= pause and b - 0.08 < raw2 - 0.3]
    if len(ps) >= 2 and ps[1][1] - ps[1][0] >= title_pause and ps[1][0] - ps[0][1] <= title:
        return round(ps[1][1] - 0.08, 2)
    return round(ps[0][1] - 0.08, 2) if ps else None


def narration_end(silences, after, duration, matched=None):
    """Where the reading ends, after [after] seconds: the narrator's pauses are digital silence, and
    closing music (some files end with about 20 s of it) has none, so at the pause before the first
    long stretch without one; with no music, at the silence the file ends in. With music under the
    last verses too (John), where the match ended ([matched])."""
    later = [d for d in silences if d[0] > after + 1.0]
    if not later and matched is not None and after < matched < duration:
        return matched
    for d1, d2 in zip(later, later[1:]):
        if d2[0] - d1[1] >= MUSIC:
            return d1[0] + 0.05
    return later[-1][0] + 0.05 if later and later[-1][1] >= duration - 0.5 else duration


def said(book, chapter, psalm_title=None, title=None):
    """What's said before a chapter's first verse: "Chapter seven.", "Psalm three. A Psalm of David,
    when he fled from Absalom his son."; with another book's title before it, in a file of several.
    None for a book read with no headings (UNREAD)."""
    if book in UNREAD: return None
    words = ("Psalm " if book == "Psalms" else "Chapter ") + spoken(chapter)[0][0].upper() + spoken(chapter)[0][1:] + "."
    if psalm_title: words += " " + psalm_title
    return (title + ". " + words) if title else words


def main():
    osis, folder, results, workers = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4])
    only = sys.argv[5:]
    os.makedirs(results, exist_ok=True)
    text, psalm_titles, titles = kjv_text(osis)
    jobs = []
    for name in sorted(os.listdir(folder)):
        if only and name not in only: continue
        books = books_of(name)
        if not books: print("no book in", name, flush=True); continue
        chapters = [(b, c, text[(b, c)], said(b, c, psalm_titles.get((b, c)), titles.get(b) if b != books[0] and c == 1 else None))
                    for b in books for c in sorted(c for (bb, c) in text if bb == b)]
        out = os.path.join(results, re.sub(r"[^\w]+", "_", os.path.splitext(name)[0]).strip("_")[:80] + ".json")
        jobs.append((os.path.join(folder, name), chapters, out))
    jobs.sort(key=lambda j: -os.path.getsize(j[0]))
    with Pool(workers) as pool:
        for out, note in pool.imap_unordered(job, jobs):
            print(os.path.basename(out), note, flush=True)


if __name__ == "__main__":
    main()
