# Verse timings for recorded Bibles

Makes the files in `data/audio_timing/`: for a recording of the Bible, where each verse starts and
ends in its audio file, so the app can play the recording and follow along verse by verse (backlog
item 21). The recordings themselves never go in this repository; only the timings do.

Four recordings are timed: Faith Comes By Hearing's narrated KJV and YGFM's Telugu Audio Bible as
below, the KJV audiobook with read-along text the same way but a block of chapters at a time, and the
KJV Dramatized Audio by its words alone (see the end of "How it works").

## How it works

For each chapter (`timing.py`):

1. espeak reads the chapter's heading and verses from the app's own text, in one call, with an exact
   silent gap after each, so where each verse starts in its reading is known exactly.
2. The reading is matched to the recording by its sound: MFCC features every 20 ms, and dynamic time
   warping (`dtw2.c`) in a band around the straight line from start to end.
3. espeak reads at the narrator's pace, worked out from the chapter's length, and then a little
   slower and a little faster: three readings, three matches.
4. Each verse's start is moved onto the narrator's nearest pause, and the three readings vote.
5. Each verse ends where the pause before the next one begins.

Then `refine.py` chooses each start among the pauses near it. It weighs what the matching found
(held tightly where its three readings agreed), how long each pause is (a verse usually follows a
longer one) and whether each verse then takes about as long as its text. It also keeps verse 1 from
starting inside the chapter's spoken heading, where the matching had put it in 211 Telugu chapters
and 67 KJV ones, mostly on the pause between the book's name and the chapter's number (afterwards 1
and 17, most of those psalms with no title, straight after a short heading). How long each heading
takes is espeak's length for it, times how much longer the narrator takes over that book's headings
(`books.py` has what each narrator says). Verse 1 can still come later than that: a psalm's title is
read after its heading.

Tested on starts all three readings agreed on: knocked 1.5–4 s off, it put back 96% of them (150 KJV
chapters); moved 0.4–2.5 s onto the nearest other pause, as the matching goes wrong, it put back
90–94% of them in four Telugu books, where about 20% would be right if left alone. It moved 6 of the
4,277 other starts there.

Last, `voice_check.py` checks the starts with the narrator's own voice: verses that begin with the
same word (దేవుడు, మరియు) should sound alike just after their starts. Where a verse's first half
second matches that word, at the other verses' starts, clearly better more than 0.3 s earlier, its
start had landed on a pause after the first word, and it's moved back to where the word begins. It
can check the verses whose first word begins at least 8 in the same file: about half of them.

For the Telugu, that gets most verses right, but not all to the word: espeak's Telugu voice is
far from this narrator's, and he pauses inside verses as much as between them. So every word is then
placed by a forced aligner trained on the narrator himself (`telugu_words/`, the Montreal Forced
Aligner, which uses Kaldi). Its training material is 7,000 verses (21 hours) whose boundaries came
out solid above; each word's sounds come from its letters (`telugu_g2p.py`: Telugu spelling is
nearly phonetic). It then aligns each chapter's whole text, heading first, and each verse starts
where its first word does (`words_to_verses.py`). Checked by the narrator's own voice as below, on
Genesis: within 0.15 s of where the verses' first words begin, 76% of starts after the matching, 82%
after the voice check, 89% by the words.

A recording with one file per book (the Telugu one) is split first (`run_telugu.py`). Its chapters
were joined with a moment of digital silence, but not always, and some joins are in the middle of a
chapter. In places every pause was silenced in editing (a noise gate), so a quick run of silences,
three or more each within 20 s of the last, isn't taken for joins. The chapters are then fitted to the
stretches between joins by their expected length. A stretch can hold several chapters, which are
timed together and split at their spoken headings, or none (an interlude).

The KJV audiobook with read-along text (36 M4As, one a book or a few books together, one reader) is
timed by sound too, a file at a time (`run_kjv_books.py`): about ten minutes of chapters matched
together with the one after them, and the next block starting at that one's heading as the match found
it. espeak's reading keeps the narrator's pauses around each heading (about 2.5 s before "Chapter two",
1.7 s after), and quiet, which is digital silence in this recording, matches as silence in both
(`mfcc`'s `silence`), so that headings meet headings. A block is matched in two passes, first roughly
on tenth-of-a-second frames with the reading's pace held between half and twice the narrator's, then
finely around that path (`match_within`). Each heading (the book's name and the chapter's: "Isaiah,
chapter forty-nine") is then put on the narrator's pauses: on the pattern nearest where the match put
it (a pause, a phrase of no more than 2.8 s, a pause), and after a plain heading, verse 1 where the
pause after it ends; or where the narrator's long pause before a heading ends, about 3 s, longer than
nearly all inside verses (5 of Psalms' 17,000), the nearest within 12 s. Neither may come before the
last verse of the chapter before has started: a block's first chapter is matched apart from the one
before it, and could be put inside it (Psalm 102). Where the pattern and the long pause disagree (a
psalm's title can throw the match, and a verse's last phrase after a pause of 1.5 s looks like a
heading: "There is no peace, saith the LORD, | unto the wicked"), the heading is the one that speech
recognition hears "Chapter N" just after; where it hears neither, the pattern if the pause before it is
1.7 s or longer, as a heading's is. A later book in a file starts with its title, then a pause and
"Chapter one" ("The First Epistle of Paul the Apostle to the Corinthians | Chapter one"): there the
chapter starts where the last pause of 1.5 s or more before "Chapter one" ends, back from where speech
recognition hears it (in a book of one chapter, Obadiah, Philemon, 2 and 3 John and Jude, from where it
hears verse 1's first words). In Psalms the reader puts a short title of their own between "Psalm two"
and verse 1 ("The reign of the LORD's anointed"), mostly not the KJV's, so there verse 1 starts where
the second pause after the heading ends, if that pause is about a second long after no more than 4 s of
speech, as a title's is, and otherwise where the first does (`titled_first`); Psalm 119's starts after
"Aleph". After refining, a start beside a short word that stands alone between two pauses ("So | Naomi
returned") moves to the longer pause (`refine.short_words`). John is read with no headings and with
music between its chapters, so there espeak reads none and a chapter starts with its first verse. A
file's last verse ends before its closing music, where the narrator's digital silence stops for good,
or in John, where the match ended.

The KJV Dramatized Audio (the Internet Archive: one MP4 per book, 76 hours, read by a cast) is timed
by its words alone (`english_words/`): every word placed by the Montreal Forced Aligner's pretrained
English model (`english_mfa`, with its US English dictionary; the 4,570 words said that the dictionary
hasn't are spelled out by its pretrained G2P model). Besides the verses, the recording says each book's
title (mostly as the KJV prints it; Genesis just "Genesis"), each chapter's number ("Chapter two"), in
Psalms "Psalm two" and the psalm's title, which the app's text hasn't (`psalm_titles.json`, from a
public KJV), and Psalm 119's Hebrew letters; the aligner is given all of it (`kjv_text.py`).

A book is far too long to align in one piece, so `chain_align.py` takes it about ten minutes at a
time, every book's next stretch in one run of the aligner, round after round. A stretch holds whole
chapters and ends with an unknown word to take whatever of the next chapter it reaches into. The
aligner fits a stretch's words in from its very first moment, so each stretch starts just after the
last word the one before placed (at most a second after: the aligner can call speech that follows
silence, once a minute and a half of it). A stretch whose last words were squeezed in (too little of
the recording for them) is tried again, longer.

The aligner goes wrong where the cast's voices are far from what it was trained on (a crowd crying "hide
us" in Revelation 6, the serpent in Genesis 3): it stretches a word over seconds of speech not its own,
and carries on placing the words after it late. So a chapter with a word placed as longer than 2.5 s
isn't taken, nor anything after it in its stretch; it's tried again on its own from the end of the one
before, and taken as it comes then, its verses marked unsure. As its end isn't to be trusted, the next
chapter starts from its heading as pocketsphinx's keyword spotting hears it ("chapter seven",
`find_heading.py`). Verses the aligner put past that are spread over what's left of the chapter by
their text's length, unsure too. Then each verse starts 0.05 s before its first word and ends 0.1 s
after its last, and each chapter starts with its heading (`words_to_verses.py`).

Even so, where the aligner went wrong at a chapter's end and the heading after it wasn't heard, the
next chapters could start in the wrong place one after another. Speech recognition finds those
(pocketsphinx hears about half the longer words of a verse timed rightly, next to none of one timed
wrongly), and `anchor_repair.py` times such a run again: each chapter's heading looked for near its
share of the run's span, then each chapter aligned alone from its heading to the next one's. A long
book can be timed as several chains at once in the same way, each starting from a heading heard.

## Running it

Needs Python 3 with NumPy, ffmpeg, espeak-ng (with its Telugu voice for Telugu) and a C compiler.

```sh
gcc -O3 -shared -fPIC -o libdtw2.so dtw2.c -lm

# KJV, Faith Comes By Hearing's narrated recording (ENGKJVO1DA, ENGKJVN1DA): one file per chapter.
# Where two zips hold the same file, the first one given is used, so replacement files go first.
python3 run_kjv.py kjv.tsv results/kjv 4 ENGKJVN1DA.zip replacements.zip ENGKJVO1DA.zip
python3 apply_refine_kjv.py results/kjv kjv.tsv 4 ENGKJVN1DA.zip replacements.zip ENGKJVO1DA.zip
python3 export.py kjv results/kjv kjv.tsv ../../data/audio_timing/kjv.json

# Telugu, one file per book (Psalms in two)
python3 run_telugu.py ../../app/src/main/assets/telugu kjv.tsv results/te 4 telugu_*.zip
python3 apply_refine_te.py results/te ../../app/src/main/assets/telugu 4 telugu_*.zip
python3 voice_check.py results/te ../../app/src/main/assets/telugu 4 telugu_*.zip

# ...then word by word, with the Montreal Forced Aligner 3 (conda-forge), about 2 hours in all
conda create -p ./mfa -c conda-forge montreal-forced-aligner && export PATH=$PWD/mfa/bin:$PATH
mfa configure --disable_use_postgres -j 4
python3 telugu_words/to_flac.py results/te audio telugu_*.zip
python3 telugu_words/build_corpus.py results/te ../../app/src/main/assets/telugu corpus 7000
mfa train corpus/train corpus/dict.txt te_model.zip --audio_directory audio --single_speaker -j 4 \
    --config_path telugu_words/train.yaml
mfa align corpus/align corpus/dict.txt te_model.zip aligned --audio_directory audio --single_speaker \
    -j 4 --output_format json --beam 20 --retry_beam 100
# (15 chapters were given up on at that beam: aligned again alone with --beam 400 --retry_beam 2000,
# their words added to aligned/)
python3 telugu_words/words_to_verses.py aligned results/te ../../app/src/main/assets/telugu results/te_words
python3 export.py te results/te_words kjv.tsv ../../data/audio_timing/telugu.json

# 15 Nov 2026: the app's Telugu became BSI's own text (backlog 56), which moved some verses' boundaries.
# Those verses timed again between the boundaries that didn't move (retime_moved.py), from the 34 files
# with such verses in one folder, named as they came; then written into the timings.
python3 retime_moved.py ../../data/audio_timing/telugu.json 00623a8^ ../../app/src/main/assets/telugu \
    recordings 3 --test=200
python3 retime_moved.py ../../data/audio_timing/telugu.json --apply

# The KJV Dramatized Audio (Kjv1-10.zip, kjv11-20.zip, kjv21-40.zip, kjv41-66.zip in zips/), with the
# aligner above and its English models, and pocketsphinx (pip) in the Python $KWS_PYTHON names
mfa model download acoustic english_mfa && mfa model download dictionary english_us_mfa
mfa model download g2p english_us_mfa
python3 english_words/prepare.py books zips drama
python3 english_words/prepare.py words kjv.tsv ~/Documents/MFA/pretrained_models/dictionary/english_us_mfa.dict drama/oov.txt
mfa g2p drama/oov.txt english_us_mfa drama/oov.dict
python3 english_words/prepare.py dictionary ~/Documents/MFA/pretrained_models/dictionary/english_us_mfa.dict \
    drama/oov.dict drama/english_kjv.dict
python3 english_words/chain_align.py kjv.tsv drama/flac drama/english_kjv.dict english_mfa drama/chain 4
# Runs of chapters timed wrongly (their sampled verses' words not heard): timed again from their headings
python3 english_words/anchor_repair.py drama/chain/state.json kjv.tsv drama/flac drama/english_kjv.dict english_mfa \
    drama/repair "Exodus:14-26" "Revelation:14-22"
# Chapters it still couldn't place, again each on its own, with a wider search
python3 english_words/anchor_repair.py drama/chain/state.json kjv.tsv drama/flac drama/english_kjv.dict english_mfa \
    drama/retry --beam=100,400 "Exodus:23-23" "1 Samuel:25-26" "Jeremiah:51-52" "Matthew:21-21" "Revelation:17-17"
# Jeremiah 50, which had taken in a minute of 51 (heard by speech recognition after the retry)
python3 english_words/anchor_repair.py drama/chain/state.json kjv.tsv drama/flac drama/english_kjv.dict english_mfa \
    drama/retry2 --beam=100,400 "Jeremiah:49-51"
# 1 Samuel 25, whose first verses had been put up to half a minute late (found by the checks by ear
# below), between where 24 ends and 26's heading as heard
python3 english_words/anchor_repair.py drama/chain/state.json kjv.tsv drama/flac drama/english_kjv.dict english_mfa \
    drama/retry3 --beam=100,400 "1 Samuel:25-25@6103.5-6541.8"
python3 english_words/words_to_verses.py drama/chain/state.json kjv.tsv drama/members.json drama/mp4_lengths.json \
    results/drama
python3 export.py drama results/drama kjv.tsv ../../data/audio_timing/kjv_dramatized.json
# The verses it was unsure of, checked by ear on a page that played each one (english_words/checked_by_ear.json)
python3 english_words/fold_checked.py ../../data/audio_timing/kjv_dramatized.json english_words/checked_by_ear.json \
    ../../data/audio_timing/kjv_dramatized.json

# The KJV audiobook with read-along text (New_english.zip's 36 M4As in recordings/, named as they came),
# with pocketsphinx (pip) in the Python that runs it and the KJV as OSIS (eng-kjv.osis.xml, from the
# seven1m/open-bibles repository on GitHub, for the psalms' titles and the books' own titles)
python3 run_kjv_books.py eng-kjv.osis.xml recordings results/books 4
python3 export.py books results/books - ../../data/audio_timing/kjv_audiobook.json
# Ruth, checked by ear on the sample page, on the timings played there (english_books/)
python3 english_words/fold_checked.py ../../data/audio_timing/kjv_audiobook.json english_books/checked_by_ear.json \
    ../../data/audio_timing/kjv_audiobook.json english_books/ruth_sample.json
```

`kjv.tsv` is the app's KJV text, one verse per line: book, chapter, verse, text. Results are kept
chapter by chapter (book by book for Telugu), so a run that stops can be started again to finish.

## What came out (14 Oct 2026)

- KJV: all 1,189 chapters and 31,102 verses (79.9 hours). The three readings agreed on 96.2% of
  verse starts, and the refinement moved 2.2%. 300 chapters had been lost from the first download
  of `ENGKJVO1DA.zip` (long runs of zeros in the file), and 4 more were cut off. They were timed from
  replacement files, each identical to the original by size and checksum.
- Telugu: all 1,189 chapters and 31,101 verses (96.7 hours, 67 files). The three readings agreed on
  93.3% of verse starts, and the refinement moved 3.5%. Checked by ear, some verses started a word
  late; the voice check moved 362 starts back (1.2%). Played a verse at a time, they still ran into
  the next verse or were cut short here and there, so every word was then placed by the forced
  aligner: all 1,189 chapters. Its starts agree with the earlier ones to within 0.15 s for 96% of
  verses and differ by more than 0.3 s for 2.9%. Each verse's length follows its text's
  (median correlation 0.98 a chapter). 56 chapters were read on from the one before with no join,
  and were split at their spoken headings. In Deuteronomy 23 every pause had been silenced in
  editing, which at first was taken for joins and put chapters 23 to 28 out of place.
- Telugu, timed again (15 Nov 2026): BSI's own text (backlog 56) moved 132 verse boundaries in 79
  chapters, 216 verses. 37 fell where another of the old text's boundaries had (verses numbered
  otherwise: John 6:35–49 and 1 John 5:8–20 had been a verse off) and kept those times. The other 95
  were placed between the boundaries either side that didn't move (`retime_moved.py`): 85 between
  verses, and 10 inside verses BSI prints together, where the cut can fall mid-phrase. Acts 8:37, which
  the old text hadn't, is in the recording: it had been timed as part of the verse before it in that text
  ("Philip and the eunuch went down…", 18 s), now its own 13 s. Tried on 200 boundaries that hadn't
  moved, whose times were checked by ear: 98% within 0.15 s (median 0.02 s). In the other 5 the readings
  agreed on a pause up to 1.6 s off, each verse starting with a word too rare in its book for the voice
  check. Of the 95 placed, the readings disagreed on 6, listed as unsure (Genesis 27:29, Jeremiah 48:44,
  Mark 11:10, Proverbs 17:15, 19:3 and 27:21), and the voice check moved one start (Proverbs 27:19).
- KJV Dramatized Audio (19–20 Oct 2026): all 1,189 chapters and 31,102 verses (76.1 hours, 66
  files), every word placed. The aligner went wrong in places where the cast's voices, music or effects
  are far from what it knows: a crowd in Revelation 6, the serpent in Genesis 3, the Song of Moses
  and Sinai in Exodus 15–20. Carried on, that put runs of chapters out of place (Exodus 14–26,
  1 Samuel 25–31, 1 Kings 14–22, Matthew 21–28, Revelation 14–22, found by speech recognition); those
  50 chapters were timed again from their headings. The 6 it still couldn't place were timed again
  each on its own with a wider search (`--beam=100,400`): Exodus 23, 1 Samuel 25 and 26, Matthew 21
  and Revelation 17 placed, and Jeremiah 52 from its heading, about two and a half minutes earlier
  than it had been put. Jeremiah 51 still wouldn't fit: Jeremiah 50 had been run on a minute into it,
  which speech recognition then heard, and Jeremiah 49 to 51 timed again from their headings were
  all placed. 28 chapters were taken with a word placed impossibly long, and their 911 verses
  (2.9%) marked unsure. Every one of those was then played and checked by ear (20 Oct): 667 passed,
  the starts of 100 confirmed or moved a quarter second at a time, and 144 given new starts where
  the aligner had them wrong, by up to 38 s (1 Samuel 24 and 26, 1 Chronicles 4, John 12 and
  Exodus 24 above all). That turned up 1 Samuel 25, which had been taken as placed: its first 17
  verses were up to 32 s late, and it was timed again between its neighbours. No verse is unsure. The recording also says "This concludes disc number …" here and there,
  from its CDs.
- KJV audiobook with read-along text (13 Dec 2026): all 1,189 chapters and 31,102 verses (85.3 hours,
  36 files). The three readings agreed on 94.3% of verse starts, and refining moved 3.1% more than 0.3
  s; 337 starts moved off a short word that stood alone. Ruth, the sample, was checked by ear first: of
  its 85 starts the new timing put 84 within 0.3 s of the ear's (Ruth 4:22, 0.34 s before it, where the
  speech begins). Speech recognition hears 1,026 of the 1,103 headings after another chapter of their
  book, each just after where it was put but Deuteronomy 23's, where something unclear is said in the
  pause before "Deuteronomy, chapter twenty-three" and verse 1 was put on the heading; a transcript of
  each of the other 77 begins with its heading. Before the pattern and the long pause were settled by
  it, 15 headings had been put on a pause in the chapter before's last verse ("There is no peace, saith
  the LORD, | unto the wicked"), cutting it short and starting verse 1 on the heading (Esther 8, Isaiah
  49, Psalm 102), or after the book's name (2 Thessalonians 3). Of the 30 books that start inside a
  file, 13 had started in the wrong place: 10 with the last words of the book before (the "Amen" ending
  most of Paul's letters and 1 John; Amos's "saith the LORD thy God"), 3 after their own title (2
  Corinthians, Ephesians, Hebrews); each now starts at its title, as a transcript shows. In 19 psalms
  verse 1 had started on the reader's title for the psalm, or after its own first words, and now starts
  after the title; Psalm 18's still starts too early, as the reading goes on to the KJV's own title
  ("To the chief Musician … And he said,") before verse 1. In four
  chapters whose heading has a pause inside ("Joshua, | chapter two") verse 1 had been put on "chapter
  two" (Joshua 2, Isaiah 7, Jeremiah 3 and 4), and two files' first chapters had started away from
  their heading (Psalm 1, Song of Solomon 1); both fixed. The 817 verses most likely to be off, in 551
  chapters, are on a page for checking by ear: those where the matching disagreed most, the refining
  moved the start far or the length is odd for the words, less any that speech recognition hears just
  where it starts.
