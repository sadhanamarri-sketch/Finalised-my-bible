# తెలుగు బైబిల్ (Telugu Bible)

A Telugu-only Bible reader. It is a separate app (`com.mybible.telugu`) in the
same repository as My Bible, so both can be installed together. It works fully
offline and asks for no permissions.

| Tab | What it does |
|---|---|
| చదవండి | Scroll a chapter, swipe sideways for the next. Tap a verse to highlight, copy, share or see cross-references. |
| వచనాలు | One verse per screen, swiped vertically, through the whole Bible. A highlighted verse fills the screen with its colour. |
| వెతకండి | Word search and references ("యోహాను 3:16", "John 3:16", "రోమా 8:28"). |
| హైలైట్లు | Highlighted verses by colour. Open one in the reader, or swipe through them one at a time. |

Anything opened from a list returns to the same place in that list on Back.

## Why it does not share code with `:app`

The main app cannot show Telugu without English: Telugu is written onto rows
created by a KJV download, and cross-reference previews are English. This app
bundles the text and references instead and holds them in memory, so there is no
database, import step or network code.

## Data

`src/main/assets/` is generated from `app/src/main/assets/telugu/` by
[`tools/build-telugu-assets.py`](../tools/build-telugu-assets.py), which documents
the formats. Things to know about the text:

- It has 31,101 verses. Exodus 7:25 is merged into 8:1, and 3 John 15 into 14;
  cross-references to them are redirected.
- The script removes stray Latin marks and doubled spaces left by scraping. It
  changes no Telugu letters.
- Many words are still split by a stray space (`కటా క్షము`). The text is left
  alone; search ignores such a space and lists those verses last.
- Search treats a final ం as matching మ, so విశ్వాసం finds విశ్వాసము.

Cross-references are from openbible.info (CC BY), most relevant first. Font
licences are in `licenses/`.

## Build

    gradle :telugu:assembleDebug
    gradle :telugu:testDebugUnitTest   # also saves pictures of each screen in build/screens
