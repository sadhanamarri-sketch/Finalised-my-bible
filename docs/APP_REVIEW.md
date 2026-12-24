# App review, 24 December

From reading the code, measuring the downloads and a few tests on a computer. Not run on a phone, and no
page was looked at on screen. First launch, downloads, backup, reminders, Settings, the tour, the widget and
the audio service were read through; the Reader, Verse Scroll, Notes and Search were only checked in parts.

## A. First launch and the download
*Done 24 Dec (backlog 76): the Bible comes with the app, packed much smaller than measured here (15 MB). Nothing
downloads, so 1 to 8 are gone, and an update removes the 108 MB the old download left on the phone.*
1. **The download stops if Android closes the app.** `BibleDataImportWorker`: restarted in the background, it
   asks for a foreground service, which Android 12+ refuses there, so the work fails until the app is opened again.
2. **It isn't tried again.** `doWork` always reports success, there's no network condition and no backoff.
   Greek, Hebrew and cross references fail without a word.
3. **Nothing partly downloaded is kept.** The KJV is saved only once all of it has arrived; the others file by file.
4. **Memory.** Each Greek and Hebrew file is held whole. The largest (Joshua to Esther, 24.5 MB) ran out at a
   96 MB limit and passed at 128 MB, on a computer. Running out isn't caught, so it would close the app.
5. **Size.** 26.5 MB comes down (118 MB unpacked); the banner says "~10MB". The Greek and Hebrew dictionaries
   (2.2 MB) download only at the first word tapped, so offline that first tap fails.
6. **Slow Telugu step.** 31,000 verses are saved one at a time; together was about 25 times faster on a computer.
7. **Opened first with no internet:** an empty page with an error banner.
8. **The notification** has no progress, and isn't seen on Android 13+ unless notifications are allowed.

**Best fix: ship the data in the app**, ready made. Measured at 108 MB unpacked, 34 MB zipped: the app would go
from about 41 MB to about 70 MB before any shrinking (see E2). It removes 1 to 5, 7 and 8, and most of 6.

## B. Notes and backup
*Done 24 Dec: 2, 3, 4 and 6 with the sign-in page (backlog 75), 5 with the reminders (77).*
1. **Android's own backup probably isn't working.** Its limit is 25 MB an app, and the Bible database (about
   108 MB) isn't left out, so notes likely aren't backed up either. *Gone with A: that database is no more, and
   what the app keeps is well under 1 MB. To see on a phone: Settings, Google, Backup lists the app.*
2. **Drive's permission screen comes back when refused.** `driveConsentLauncher` tries again whatever was answered.
3. **"Back up" can replace a Drive copy it couldn't read.** If the download fails or can't be read it uploads
   anyway, dropping notes only another phone had. (The daily backup stops on a failed download, but not on an unreadable copy.)
4. **Signing in doesn't offer to restore, or turn daily backup on.** Daily backup is off, and hidden until signed in.
5. **"Export file" says nothing**, saved or failed.
6. **Cancelling sign-in shows an error with a code.**
7. App settings (theme, sizes, reminders) aren't in the backup.
8. **The sign-in method is the old one** (`GoogleSignIn`). Google took it out of its sign-in library in version
   22.0.0; the app is on 21.2.0, which still has it, so it works but the library can't be updated. The new way is
   in two parts: AuthorizationClient for permission to use Drive (all the backup needs), and Credential Manager for
   who's signed in (AuthorizationClient doesn't give the email that Settings shows). AuthorizationClient can be had
   without a screen open, as the daily backup needs, and gives a token without asking again once allowed; not tried
   yet. Only `DriveBackupManager` and `MainViewModel` use the old one.

## C. Notifications and reminders
*Done 24 Dec (backlog 77).*
1. **Refused permission, reminders still show as on**, and nothing ever arrives. Say so, with a button to phone settings.
2. **On without hours chosen, nothing is sent.** Start with a time already filled in.
3. Phones that put apps to sleep (Samsung) can stop reminders and the daily backup. A short help note.

## D. Welcome, looks and movement
*1 to 3: what's left is drawn, to choose from (backlog 78).*
1. **No setup.** First launch is only "quick tour or everything?". Proposed, each step skippable: looks and Telugu,
   sign in and restore (done 24 Dec, backlog 75), reminders (done 24 Dec, backlog 77). Left: looks and Telugu.
2. **Skip on the short tour still says "That's the essentials!"**
3. **The tour leaves out Verse Scroll and reading aloud.** Back during it isn't handled.
4. **No "follow the phone" theme**; the app always starts dark.
5. **Weak contrast.** Gold headings in Light 4.0:1 and small text on Sepia's cards 4.0:1 (4.5:1 is the guideline).
6. **Screen readers.** Settings' switches have no name or on/off state; no page marks its headings.
7. **Small buttons.** Close and Read aloud in the verse sheet, and ✕ on "Return to…", are 24 wide; 48 is the guideline.
8. **Only Verse Scroll follows the phone's "remove animations"** setting directly.
9. **Tablets and sideways:** the Reader's lines run the full width.
10. **Settings is one long page.** Group it; show sizes without "px"; one switch for Greek and Hebrew, not two that move together.
11. No About page: version, credits, privacy, contact.
12. Tabs all zoom and fade; the pages over them slide. One consistent movement would feel calmer.

## E. Release
1. **Google Play:** new apps and updates must target Android 16 (API 36) since 31 August 2026; this targets 35.
2. **The release isn't shrunk.** Code is 15.6 MB of the 41 MB (51 MB since A); turning shrinking on should cut much of it. Needs a careful test.
3. The version is always 1 (1.0.0); Play needs a higher number each time.
4. No crash reports, so a phone's crash is only known if someone says so.
5. Unused: the old widget's code.

## Already good
Notes save as they're written; reading aloud handles calls, unplugged headphones and the lock screen; deletes have
Undo; backups merge and remember deletions; most text contrast is good, and Classic Dark's all is.

## Order proposed
1. Data inside the app (A): done. 2. Backup and reminders (B2 to B6, C): done. 3. The welcome step left, the tour,
and the new sign-in method (D1 to D3, B8).
4. Looks and accessibility (D4 to D12). 5. Release (E), sooner if it's going on Play.
