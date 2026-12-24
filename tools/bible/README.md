# The Bible in the app

`make_bible_data.py` packs the Bible, and what the app shows beside it, into `app/src/main/assets/bible`:
seven files, 15 MB. The app reads them where they are, a chapter or an entry at a time (`Pack.kt`,
`BibleData.kt`), so it has nothing to download and keeps nothing more on the phone.

```sh
python3 make_bible_data.py SOURCES_DIR                 # everything, in about 20 seconds
python3 make_bible_data.py SOURCES_DIR telugu webster  # only these, from the files here
```

`SOURCES_DIR` is a folder of your own: the files it lacks are downloaded into it (127 MB), and each must be
the very file this was last run with (its SHA-256 is in the script). To take in a newer one, put its new sum
there, and look over what changed. The app's tests (`BibleDataTest`) read the packed files.

## Sources and licenses

- **English**: the King James Version, public domain, from
  [open-bibles](https://github.com/seven1m/open-bibles) (`eng-kjv.osis.xml`, with the words of Jesus marked).
- **Telugu**: the Old Version (O.V.), given for the app by the Bible Society of India. Kept in `telugu/`, a
  file for each book, written by `tools/telugu/apply_bsi_text.py`.
- **Greek and Hebrew words**, and **their dictionaries**: TAGNT, TAHOT, TBESG and TBESH. Data created by
  [STEPBible.org](https://www.stepbible.org) based on work at Tyndale House, Cambridge, CC BY 4.0, from
  [STEPBible-Data](https://stepbible.github.io/STEPBible-Data). It may be put in software and reformatted for
  it, but its files aren't to be posted elsewhere: they aren't kept here.
- **Cross references**: [openbible.info](https://www.openbible.info/labs/cross-references/), CC BY, as they
  were on 1 Feb 2016, from [bible_databases](https://github.com/anAgent/bible_databases).
- **English dictionary**: Webster's of 1828, public domain, in `webster1828.json`.

Settings gives the credit in the app.

## What's changed from the sources

- Greek: the words the King James' text or Nestle-Aland's has, not those only in other manuscripts. Where
  STEPBible numbers a verse as newer Bibles do, its words are under the King James number it gives beside it
  (48 verses in all: John 7:53, Romans 16:25-27, 2 Corinthians 13:13-14 and Philippians 1:16-17 have no others).
- Hebrew: without the blanks for words the margin says to leave out. A psalm's title is verse 0.
- The dictionaries: the markup is taken out, and an entry's source is on a line at its end. Two numbers the
  text has and the dictionary doesn't are given the entry of the same word (`SAME_WORD`).
- Cross references: a passage running on into the next chapter ends with its first one; links from a verse to
  itself are left out.
- Webster's: only the entries of plain letters, a to z, as the app looks words up by those.

## Worth knowing

- Exodus 7:25 has no Telugu of its own: BSI prints it with 8:1.
- STEPBible has the notes old printed Bibles put at the end of a letter ("Written to the Romans from
  Corinthus…") with the words of its last verse, so they show there.
