# Verse timings

Where each verse starts and ends in four recordings of the Bible, for playing them in the app and
following along verse by verse (backlog item 21). The recordings stay on the phone, never here. Made
with `tools/audio_timing`.

The app carries the files as assets (`app/build.gradle.kts` adds this folder's parent, so they're
`audio_timing/kjv.json` and so on there), read by `audio/RecordingTimings.kt`. `audio/Recordings.kt`
matches the files in the folder chosen on the phone to `files` by name, and takes a file only when its
length is the one given there. An English folder is taken for the KJV recording it holds the most
chapters of: `kjv_audiobook.json`'s, `kjv_dramatized.json`'s or `kjv.json`'s.

Each file is JSON:

```json
{
  "recording": "which recording, and how its files are laid out",
  "how": "how the timings were made",
  "files": {"A01___01_Genesis_____ENGKJVO1DA.mp3": 293.02, ...},
  "chapters": {
    "Genesis 1": {
      "file": "A01___01_Genesis_____ENGKJVO1DA.mp3",
      "start": 0.0, "end": 293.02,
      "verses": [[6.55, 9.58], [10.43, 19.53], ...],
      "unsure": [6, 9, 29]
    }
  }
}
```

- Chapters are keyed by the app's book names and chapter numbers ("Psalms 23", "Song of Solomon 2").
- `file` is the recording's file name. `start` and `end` are the chapter's place in that file, in
  seconds. A chapter's span includes its spoken heading, which comes before verse 1.
- `verses` holds each verse's `[start, end]` in seconds from the start of the file, in verse order:
  the first is verse 1. A verse ends where the pause before the next one begins, never after the
  next one starts.
- `unsure` lists the verses whose three matching runs disagreed by more than 0.3 s. Their starts were
  then chosen by the refinement step, but they're the likeliest to be off.
- `files` gives each recording file's length in seconds, to check against the file on the phone, so
  a different recording is never followed with these timings.

## kjv.json

Faith Comes By Hearing's King James Version, narrated by one reader (ENGKJVO1DA, ENGKJVN1DA). One
file per chapter: 1,189 chapters, 31,102 verses, 79.9 hours. The three runs agreed on 96.2% of verse
starts, and the refinement moved 2.2%. A psalm's title ("A Psalm of David") is read after its
heading and isn't in the app's text, so verse 1 starts after it.

## telugu.json

The Telugu Audio Bible from YGFM (Apostle Ratnaker), which follows the app's Telugu text verse for
verse. One file per book (Psalms in two), its chapters read one after another: 1,189 chapters, 31,101
verses (the app's Telugu Exodus 7 has 24), 96.7 hours, 67 files. A chapter's `start` and `end` are
its place in its book's file.

Every word is placed: a forced aligner (the Montreal Forced Aligner) trained on 21 hours of this
narrator's own verses learnt his voice, then lined up each chapter's whole text with the recording.
A verse starts 0.05 s before its first word and ends 0.1 s after its last. These starts agree with
the earlier timing (by pauses) to within 0.15 s for 96% of verses; `unsure` lists the 911 (2.9%)
where they differ by more than 0.3 s. This narrator leaves only 0.37 s between one verse's last word
and the next one's first (at the median; the KJV's narrator about 0.9 s), so a verse played on its
own must play just its own stretch of the file: one stopped by a clock runs on into the next verse's
first word on a phone, Bluetooth earbuds especially.

## kjv_dramatized.json

The KJV Dramatized Audio, from the Internet Archive: the King James Version read by a cast, with
music and sound. One MP4 video per book (66 files, 76.1 hours), its chapters
read one after another: the book's title first, then each chapter's number ("Chapter one", none in a
book of one chapter; "Psalm two" and the psalm's title in Psalms). A chapter's `start` is where its heading begins;
a book's first chapter starts at the file's start, with its title. `files` gives each file's length
as its movie header does; the app takes the files as they came, or their sound alone (`.m4a`, `.mp3`,
the same name), and plays only the sound.

Every word is placed by a forced aligner (the Montreal Forced Aligner, its pretrained English model),
with what's said besides the verses; a verse starts 0.05 s before its first word and ends 0.1 s after
its last. Where the cast's voices, music or effects threw the aligner, a chapter was timed again on
its own, from its heading as speech recognition hears it, so a mistake stays within its chapter.
The 911 verses (2.9%) it was still unsure of, in chapters where it placed a word impossibly long,
were each played and checked by ear (20 Oct 2026), and given their starts by hand where it was wrong
(by up to 38 s); none is listed as unsure.

## kjv_audiobook.json

The King James Version audiobook with read-along text (New_english.zip): one reader, 36 M4As, one a
book but Hosea to Malachi, Romans to Hebrews and James to Jude each in one: 1,189 chapters, 31,102
verses, 85.3 hours. A file opens with its book's title, each chapter with a heading ("Chapter one",
then "Isaiah, chapter forty-nine"; "Psalm twenty-five", some psalms with a short title of the
reading's own after it), and the reader's pauses are digital silence. A chapter's `start` is where
its heading begins, and its verse 1 after the heading (in a psalm, after that title too); in a
file of several books, a later book's first chapter starts with its title.
John is read another way: no headings, and music faded in under the last verse of each chapter and
out under the first of the next, so there a chapter starts 0.15 s before its first verse. Most files
end with about 20 s of closing music, which the last verse doesn't run into.

Timed by sound, as `kjv.json` was, but about ten minutes of chapters at a time; each heading then put
on the reader's pauses around it (where those disagreed, by where speech recognition hears "Chapter
N"). Ruth was checked by ear first (4 of its 85 starts given by hand). `unsure` lists the 1,693
verses (5.4%) whose three matching runs disagreed by more than 0.3 s, and each file's last
verse, whose end (where the closing music starts) is less certain.
