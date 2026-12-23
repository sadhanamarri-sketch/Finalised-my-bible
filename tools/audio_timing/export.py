"""Writes the timings for the app, one file per recording: each recording file's length, and for every
chapter its file, where the chapter starts and ends in it, and each verse's [start, end] in seconds;
verses where the matching's runs disagreed are listed as unsure.

usage: export.py kjv <results dir> <kjv.tsv> <out.json>
       export.py te <results dir> <kjv.tsv> <out.json>
       export.py drama <results dir> <kjv.tsv> <out.json>     (the dramatized KJV, english_words/)
       export.py books <results dir> - <out.json>             (the KJV audiobook, run_kjv_books.py)
"""
import sys, os, json, glob

kind, res, kjv, out = sys.argv[1:5]
order = []
if kind == 'books':
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    from run_kjv_books import BOOKS
    order = list(BOOKS)
else:
    for line in open(kjv, encoding='utf-8'):
        b = line.split('\t', 1)[0]
        if b not in order: order.append(b)

def tidy(verses):
    """A verse ends by the time the next one starts (they can overlap by a frame or two)."""
    out = [[s, min(e, verses[k + 1][0]) if k + 1 < len(verses) else e] for k, (s, e) in enumerate(verses)]
    if any(e <= s for s, e in out): raise ValueError(f'a verse ends before it starts: {out}')
    return out


chapters, files = {}, {}
if kind == 'kjv':
    for p in glob.glob(os.path.join(res, '*.json')):
        r = json.load(open(p, encoding='utf-8'))
        entry = {'file': r['file'], 'start': 0.0, 'end': r['duration'], 'verses': tidy(r['verses'])}
        if r['metrics']['unsure']: entry['unsure'] = r['metrics']['unsure']
        chapters[(r['book'], r['chapter'])] = entry
        files[r['file']] = r['duration']
    recording = ("Faith Comes By Hearing's King James Version, narrated (ENGKJVO1DA, ENGKJVN1DA): "
                 "one file per chapter.")
else:
    for p in glob.glob(os.path.join(res, '*.json')):
        r = json.load(open(p, encoding='utf-8'))
        files[r['file']] = r['duration']
        for c, ch in r['chapters'].items():
            entry = {'file': r['file'], 'start': ch['start'], 'end': ch['end'], 'verses': tidy(ch['verses'])}
            if kind == 'books':  # chapters by name, "Ruth 1"
                if ch['unsure']: entry['unsure'] = ch['unsure']
                book, number = c.rsplit(' ', 1)
                chapters[(book, int(number))] = entry
                continue
            if ch['metrics']['unsure']: entry['unsure'] = ch['metrics']['unsure']
            chapters[(r['book'], int(c))] = entry
    # a chapter ends by the time the next one in its file starts
    by_file = {}
    for e in chapters.values(): by_file.setdefault(e['file'], []).append(e)
    for es in by_file.values():
        es.sort(key=lambda e: e['start'])
        for e, nxt in zip(es, es[1:]):
            if e['end'] > nxt['start']:
                e['end'] = nxt['start']
                e['verses'][-1][1] = min(e['verses'][-1][1], e['end'])
    recording = ('The King James Version audiobook with read-along text, one reader: one M4A per book (Hosea to '
                 'Malachi, Romans to Hebrews and James to Jude each in one), the book\'s title first and each '
                 'chapter\'s heading ("Chapter one", then "Isaiah, chapter two"; "Psalm two"); John has no '
                 'headings, music between its chapters instead.') if kind == 'books' else \
                ('Telugu Audio Bible, YGFM (Apostle Ratnaker), reading the Telugu Old Version: one file per '
                 'book (Psalms in two), chapters read one after another.') if kind == 'te' else \
                ('KJV Dramatized Audio (the Internet Archive): one MP4 per book, its chapters read one after '
                 "another, the book's title first and each chapter's number (\"Chapter two\", \"Psalm two\").")

data = {
    'recording': recording,
    'how': ("espeak's reading of the app's text matched to the narration by its sound (MFCC, dynamic "
            "time warping) at the narrator's pace and a little slower and faster; each verse's start "
            "moved onto the narrator's pause, the three voting, then chosen among nearby pauses by verse "
            "length. Seconds from the start of the file.") if kind == 'kjv' else
           ("espeak's reading of the app's text, the chapters' headings and the narrator's pauses around "
            "them in it, matched to the narration by its sound (MFCC, dynamic time warping) a block of "
            "chapters at a time, about ten minutes of them, at the narrator's pace and a little slower and "
            "faster: roughly first, the reading's pace kept between half and twice the narrator's, then "
            "finely. Each heading put on the narrator's pauses: on the pattern of them nearest the match (a "
            "pause, the heading, a pause) or after the long pause before a heading; where those disagree, the "
            "one that speech recognition hears \"Chapter two\" just after. A later book in a file from its "
            "title: where the pause before that ends, back from where speech recognition hears \"Chapter "
            "one\" (in a book of one chapter, verse 1's first words). Each verse's start moved onto the "
            "narrator's pause, the three voting, then chosen among nearby pauses by verse length and by how "
            "many of the three agree; verse 1 no sooner after its heading than the narrator takes over one, "
            "and where the pause after a plain \"Chapter two\" ends, in a psalm after the reading's own "
            "title for it; a start beside a short word alone "
            "between two pauses moved to the longer pause. In John, a chapter starts with its first verse. "
            "Seconds from the start of the file.") if kind == 'books' else
           ("Every word of the app's text placed in the recording by a forced aligner (the Montreal "
            "Forced Aligner) trained on this narrator's own voice; a verse starts just before its first "
            "word and ends just after its last. Seconds from the start of the file.") if kind == 'te' else
           ("Every word of the app's text placed in the recording by a forced aligner (the Montreal "
            "Forced Aligner, its pretrained English model); a verse starts just before its first word and "
            "ends just after its last. Seconds from the start of the file."),
    'files': dict(sorted(files.items())),
    'chapters': {f'{b} {c}': chapters[(b, c)] for b, c in sorted(chapters, key=lambda k: (order.index(k[0]), k[1]))},
}
with open(out, 'w', encoding='utf-8') as f:
    json.dump(data, f, ensure_ascii=False, separators=(',', ':'))
print(f'{len(chapters)} chapters, {sum(len(e["verses"]) for e in chapters.values())} verses, {os.path.getsize(out) / 1e6:.2f} MB')
