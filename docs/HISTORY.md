# Project history

A running record of what was done to Quick Notes, the decisions behind it, and what is
still open. Newest work is at the bottom of the timeline. Add an entry when a piece of
work is finished.

## Where things stand (2026-12-09)

Branch `v3.4-features` builds **3.4** (version code 62, database version 11) on top of `3.3.1`:
active reminders in the note editor and on note cards, interactive checklists with nearby reminder
auto-complete, one-tap Directions on nearby alerts, Android Share Sheet (`ACTION_SEND` including
Google Maps links), Reminder Health Banner, inline smart reminder suggestion pills, zero-cost
Related notes in the editor, "Errands near me" map with open/closed status, flexible quiet zones
(`saved_places.mute_nearby`), "Pause nearby alerts for today", reverse-geocoded dropped pins,
expanded Settings, place + time-window reminders (location, nearby, and Quick Add), safer folder
management (rename, move-to-Unclassified or move-to-Trash), 30-day Trash with Undo snackbar,
pin-to-top and note sorting, History actions ("Clear history" and "Remind again"), upgraded
"Make Note" tab with quick reminder pills and draft preservation, home-screen widgets (Quick Add
and Upcoming Reminders), launcher app shortcuts, Quick Settings tile, local JSON backup/restore
and Markdown ZIP export, keyboard-compacted place picker panel, R8 code/resource shrinking
(27.4 MB ARM release APK, down from ~31 MB), and `AGENTS.md` project instructions.

184 JVM tests and 40 connected device tests (database, migrations 1→11, search quality, reminder
search) pass on `QuickNotes_Test`, `lintDebug` passes with 0 errors, and all screens have been
verified on the emulator in light and dark theme.

## What the app does today

- Notes in folders: create, edit, delete, move between folders. The "Unclassified" folder always exists.
- Time reminders that fire once or repeat every day, week, month or year, or on chosen days of the week.
- Location reminders set on a map (pin, radius 100 m to 2 km, optional name) that fire once or on every visit, with the app closed.
- A Reminders screen with Upcoming and History tabs. Upcoming reminders can be edited or deleted.
- Search across all folders, by words and by meaning, on the phone.
- Light, dark and system theme.

## Timeline

### Before October 2026

The app was written between 2018 and 2021 in Java: notes stored as text files, time
reminders through AlarmManager, and a location reminder that was started but not
finished. The last commit was in November 2021. In 2023 the project was upgraded to
Android Gradle Plugin 8 and some buttons restyled, but those changes were never
committed.

### 2026-10-02: taking stock

- The uncommitted 2023 changes were buried under a repository-wide change of line
  endings (99 files touched, 22 really changed). They were committed as a baseline with
  line endings normalised and a `.gitattributes` added.
- IDE settings and built `.aab` bundles were removed from version control.

### 2026-10-03: build modernisation (`4c5f15e`)

AGP 9.4.1, Gradle 9.8, compile and target SDK 36, min SDK 26, a version catalog. Target
SDK 31 was too old to publish updates on Google Play.

### 2026-10-03: restructure (`4b8dd41`)

The owner asked for the app to be made clean before adding location reminders.

- Storage moved from text files to a Room database. A note is identified by an id
  instead of its file name, so renaming or moving it is an update and titles may repeat.
- Code split into `data`, `reminders` and `ui`, with a single activity and a navigation
  graph. Dialogs and screens had been reaching into each other through static fields.
- Bugs fixed along the way: reminder times were parsed out of `Date.toString()` and
  broke in some time zones; reminders did not survive a reboot; every notification
  reused one id; the alarm receiver was exported; the location permission was requested
  but never declared.

### 2026-10-03: location reminders, repeats, history, editing (`6586c3f`)

Built together because they share the reminder model.

- Location reminders through Google Play services geofencing, with a Google Maps place
  picker.
- Repeating reminders. Each firing is kept as a history row and the next occurrence
  becomes a new row.
- Editing an upcoming reminder: the time questions again for a time reminder, the map
  again for a location reminder.
- Database versions 2 and 3.

### 2026-10-03: UI polish (`29c12e5`, branch `ui-polish`)

The owner asked for a more modern, clean look.

- Lists became flat tinted cards on white pages, with icons; folders show their note count.
- "New folder", "New note" and "Save" became extended floating action buttons.
- The note form got a large borderless title and an outlined folder selector.
- Empty states, a rounded panel over the map, vector icons throughout.

### 2026-10-03: repeat on chosen days of the week (`f31826d`, branch `weekday-reminders`)

"Like an alarm": a time plus ticked weekdays. Stored as `Repeat.DAYS_OF_WEEK` with a
`repeat_days` set. Database version 4.

### 2026-10-03: snooze, quick times, leaving a place (branch `reminder-actions`)

The owner asked what reminder features were missing and chose the three suggested first.

- **Snooze and Done.** A reminder's notification has "Done", "In 10 min" and "In 1 hour"
  buttons (`ReminderActionReceiver`). A snooze adds a new one-off time reminder for the
  note; nothing about the reminder that fired changes.
- **Quick times.** Setting a time reminder first offers "Later today", "Tomorrow morning"
  and "Next week" (`ReminderPreset`), each showing the time it stands for, with "Pick date
  and time…" leading to the questions as before. "Later today" is not offered after 9 PM.
- **Leaving a place.** The place picker has "When I arrive" / "When I leave". Stored as
  `place_trigger`; a leaving reminder is a geofence watched for exit. Database version 5.

Checked on the `QuickNotes_Test` emulator in both themes: a preset, both snooze buttons and
Done; a leaving reminder firing on exit and not while inside; an arriving one ignoring the
exit and firing on re-entry; editing a reminder from arriving to leaving. The owner's
emulator still runs the `master` build; installing this one there upgrades its database to
version 5, after which the older build can no longer open it.

### 2026-10-17: secrets removed from history; GitHub releases

- The repository is public, and its history held two signing keystores
  (`app/keyStore0.jks`, `app/keyStore1.jks`), a Google Maps API key in an old
  `AndroidManifest.xml`, old `.aab` bundles and two zip archives of an earlier copy of the
  project (which also contained the keystores). All were removed from every commit with
  `git filter-repo` and force-pushed, so **commit hashes in this file from before this date no
  longer match**. The Maps key was replaced with `REMOVED_API_KEY`.
- The old keystores and Maps key were public for years; treat them as compromised. The Maps
  key should be deleted in the Google Cloud console.
- Release APKs are now built by `.github/workflows/release.yml` on a `v*` tag, signed with a new
  release key held only in repository secrets, and published as a GitHub release with a
  SHA-256 checksum. `app/build.gradle` signs the release build only when
  `ANDROID_KEYSTORE_PATH` is set. The portfolio links to
  `releases/latest/download/QuickNotes.apk`.
- `.gitignore` now ignores keystores (`*.jks`, `*.keystore`, `*.p12`) and other secret files.

### 2026-10-24: search by meaning (pull request #6)

The owner asked for semantic search as a public portfolio piece showing retrieval and vector
search: on the phone, no cloud calls, no cost, MediaPipe's text embedder. A chat over the notes
may come later and is not part of this.

- Before starting, `master` was found rewritten on GitHub (the 2026-10-17 entry) and pull request
  #2 closed by it. `reminder-actions` was merged with the new `master` (only conflict: this file)
  and re-opened as #5, and search was built on top of it, as the owner wanted nothing dropped.
- Notes are split into passages, embedded by the Universal Sentence Encoder (MediaPipe 0.10.35,
  6 MB model in assets) on a search thread of its own, and stored in `note_chunks` with the
  model id and a fingerprint of the text. A full-text index (`notes_fts`, FTS4) finds words.
  The two rankings are merged by reciprocal rank fusion. Database version 6.
- A search screen opened from the app bar on the folder and note lists.
- The first measurements were poor: MediaPipe's model returns its "response" encoding, whose
  vectors all point much the same way (any two texts 0.7 to 0.9 similar). Subtracting a
  separate average for queries and for passages, computed from calibration texts kept apart
  from the evaluation set, took meaning-only hit@3 from 57% to 80%. Leaving common words out of
  word search, letting word matches win ties and skipping meaning for numeric queries brought
  the combined result to hit@1 70%, hit@3 90%, MRR 0.79 (`SearchQualityTest`, 34 queries).
- The release APK grew to 31 MB with ARM libraries only (58 MB with the x86 ones too).
- The release build, run on the x86_64 emulator through its ARM translation, crashed inside
  MediaPipe's native code on the first embedding. Whether a real ARM phone does the same is
  unknown. `CrashGuardedEmbedder` makes such a crash happen once: afterwards search falls back
  to words on that device. Checked on the emulator.
- MediaPipe sends Google usage statistics (not note text) with no switch to turn them off. The
  owner accepted this on condition it is disclosed; it is, in `README.md`.

### 2026-10-24: search through reminders and what is near them (pull request #6)

The owner asked for search to cover reminders too, with the reminder shown as the reason, and
for places to be recognised without being named: a store, street, school or landmark within
the reminder's circle. They also found the search screen's example too obscure.

- Waiting reminders are two more rankings in the fusion. Times are read from the query
  (`TimeQuery`: today, tomorrow, weekdays, weeks, the weekend, months, dates, parts of the day);
  a repeating reminder counts on every day it repeats. Places match by the given name, a nearby
  name, or a nearby kind with synonyms ("drugstore" for a pharmacy).
- Nearby places come from OpenStreetMap's Overpass servers, the owner's choice over Google
  Places (billing, a key in the public APK) and Android's geocoder (no shops). Only coordinates
  and radius are sent. Stored in `place_lookups` and `nearby_places`, keyed by place. Database
  version 7. On the test emulator the three sample places were looked up in about 90 seconds,
  about 50 places each: Target and CVS by the grocery reminder, Copley station by the library.
- A first check showed "gift for Mom" finding the grocery note because a gift shop was near
  it; a kind now counts only when it accounts for the whole query. Later checks while preparing
  the portfolio screenshots found "doctor", "money" and "laundry" matching reminders through
  a clinic, banks and a cleaner nearby. Now a kind-only match ranks below meaning, counts only
  within 100 m of the pin, synonyms are names for the same kind of place rather than topics,
  and generic words ("Street", the "Bank" in "Citizens Bank") don't count as names.
- Results show the reminder: "Reminder when you arrive at Grocery store, near Target",
  "Reminder Nov 2, 2026 9:00 AM · Mon, Wed, Fri", with OpenStreetMap credited below.
- Tapping a shop or landmark icon in the place picker chooses it and fills in its name, unless
  the user typed one.
- The search screen's example is now "gift for Mom" finding a "Birthday ideas" note, the
  owner's pick; checked on the emulator (second, after a note that says "gift" and "Mom").

### 2026-10-24: release 3.1

Pull requests #5 (snooze, quick times, leaving a place) and #6 (search) merged into `master`, and
3.1 (version code 56) released through the release workflow with the tag `3.1`, the way 3.0 was.
The portfolio's Quick Notes page was updated for search (Portfolio_Project#49) and merged after
the release.

The owner installed 3.1 from the site on their phone on 2026-10-24 and found everything working,
search included: the MediaPipe crash seen on the emulator was its ARM translation, not the app.
This was the app's first test on a physical phone.

### 2026-10-27: place search and saved places (branch `place-search`)

The owner asked for the place picker to work like Google Maps, typing an address or a name such
as "walgreens" and seeing the nearest matches, and for a list of saved places to tap.

- A search box floats over the map (Material `SearchBar`, opening a full-screen `SearchView`).
  Suggestions appear as the user types (after a 300 ms pause, from two letters), each with its
  address and distance from the user. Choosing one moves the pin, fills in the name (unless the
  user typed one) and zooms in to zoom 17, close enough to see the building. A first version
  zoomed out to fit the whole circle; the owner found that too far away.
- The owner chose Google Places (API New) over OpenStreetMap this time, despite the earlier
  OpenStreetMap choice for nearby places, because results should match Google's. The Maps key
  is reused. On 2026-10-27 **Places API (New) was not yet enabled** in the key's project
  (41690723671), so Google answered 403 and everything was checked through the fallback:
  OpenStreetMap's Photon (free, no key). The Google path is covered by parser tests against
  Google's documented format only, not yet by a live request.
- Photon's own order mixed CVS stores 33 and 43 km away among ones 4 km away, so its results
  (20 asked for, 8 shown) are sorted nearest first. "cvs" from Copley Square then started at
  468 m. Google's order is kept.
- Saved places: a table `saved_places` (database version 8) with name and position, saved by
  the bookmark in the name field, renamed or removed by a long press. Recent places are the named
  places of past location reminders, one per spot, leaving out those within 30 m of a saved one.
  Both appear as chips under the search box and at the top of the search list.
- Checked on the test emulator in light and dark theme: search, choosing a result, saving,
  chips, recents, Back closing the search (a first build left the screen instead).
- Published for the owner to try on their phone as the pre-release `3.2-beta` (version code 57),
  built by the release workflow from the branch. 3.1 stays the latest release and the site's
  download. A final 3.2 needs version code 58, or the beta won't update to it.

### 2026-10-27: quick add by voice or typing (branch `voice-commands`)

The owner asked for natural language anywhere in the app: say or type "Set me a location
reminder for walgreens to grab medicine and milk" and have it set. Offered rules on the phone,
an on-phone model (Gemini Nano on few phones, or a download of 500 MB or more) or an online
model (note text leaves the phone, a server to hold the key); the owner chose rules, behind an
interface so a model can replace them.

- A microphone in the toolbar (every screen but the place picker, settings and its own) opens
  Quick add; the microphone in its text box starts Android's speech recognizer, and the
  keyboard works too. (A first version started listening as soon as the screen opened; the
  owner found that too abrupt.) A card shows the
  note, when or where, and Set reminder / Change place / Change time; nothing is saved first.
- `RuleCommandReader` and `SpokenTime` (package `command`) read openings, exact times,
  repeats, arriving and leaving phrases, "every time", and notes. 16 tests over about 60
  sentences.
- Places resolve by saved name, then recent reminders, then place search nearest the user.
  "Home" unsaved sends the user to the map with a hint to save it.
- Checked on the test emulator in light and dark theme: the owner's sentence (set and stored at
  the saved Walgreens, 200 m, arriving), "buy stamps when I am near the post office" (found 401 m
  away by search), "every Monday at 7pm" (Nov 2, repeating Mondays), unsaved home (Pick on map,
  which saves the note and opens the picker; Back returns to the screen before), a polite
  request with "please". The speech dialog opened with the app's prompt; the emulator has no
  microphone, so speech itself is untested.

### 2026-10-27: release 3.2

Pull requests #8 (place search and saved places) and #9 (quick add) merged into `master`, and
3.2 (version code 58) released through the release workflow with the tag `3.2`, the way 3.1 was.
The `3.2-beta` pre-release (version code 57) stays on the Releases page; phones with it update
to 3.2. Places API (New) was still not enabled, so 3.2's place search uses OpenStreetMap until
it is; no new build is needed then.

### 2026-10-28: Google place search working (3.2.1)

The Maps key's project (41690723671) turned out to belong to a Google account the owner no
longer uses, so Places API (New) couldn't be enabled there. The owner made a new key under their
current account with Places API (New) and the Maps SDK enabled; it replaced the old one in
`local.properties`. Google search was then checked on the test emulator: "walgreens" from Copley
Square credited Google Maps, and the place-details request returned the store's location.

- Google's own order put the nearest Walgreens (359 m) last, behind ones 3 km away, so Google's
  suggestions are now sorted nearest first too, unknown distances last.
- The key is built into the APK, so this needs a release (3.2.1, version code 59) and the
  `MAP_API_KEY` repository secret set to the new key. The new key had no restrictions when it was
  added; the owner was given the package name and both certificate fingerprints to restrict it.
- With both emulators and a build running, both emulators closed by themselves during the check
  (probably memory). Run one emulator at a time while building.

### 2026-11-29: Nearby reminders (3.3)

A third kind of reminder, "Remind me near a kind of place": it goes off near any place of the
chosen kinds (pharmacy, gift shop, supermarket and about 35 others) while the user is out, and
stays waiting until marked done. The owner chose alerts while out, places ahead in the direction
of travel only, and opening hours from the start.

- **Watching**: `NearbyWatcher` geofences the nearest 60 matching places (300 m circles) plus an
  area circle around the user; leaving the area runs `NearbyRefreshJob`, which looks up the new
  area's places and re-registers. Places come from OpenStreetMap per 0.05° tile
  (`KindPlacesParser`, `kind_lookups`/`kind_places`), kept 30 days.
- **When it goes off** (`NearbyPolicy`, unit tested): kind wanted, not ruled out with "Not this
  one", not closed by its `opening_hours` (io.leonard opening-hours-evaluator; hours past midnight
  count as unknown, since the library misreads them), within 70° of the heading when moving faster
  than 9 km/h, not within 150 m of a saved place called Home, and at most once per two hours.
- Set from the note editor's menu (kinds the note suggests come ticked, `ErrandGuess`), from the
  reminders list (edit kinds, Mark done), and from quick add ("when I'm near a gift shop", "near
  any pharmacy or bakery", "near drugstores"). Database version 9 (`place_kinds` column, three
  tables, `MIGRATION_8_9` checked against Room's exported schema).
- **Not verified**: 148 JVM tests pass; the new device tests (`MigrationTest` 8→9,
  `AppDatabaseTest` kind places and alerts) were written but not run, and the feature was not
  driven in the app. The owner chose to test 3.3 themselves. GitHub Actions was down, so the
  signed release depends on the `v3.3` tag's workflow running once it is back.

### 2026-12-04: AI-Context snapshot sync removed

- The owner now works with one Claude subscription and dropped the Google Drive handoff
  between several AI tools. Removed the `sync-context.yml` workflow (which packed the code
  into Drive `AI-Context/Quick-Notes/` on every push to `master`), its scripts in
  `.github/ai-context/`, `.ai-context.json`, `repomix.config.json`, the `.ai-context-out/`
  ignore line and the "Multi-agent handoff and code snapshots" section of `CLAUDE.md`.
  The app and the release workflow are unchanged.

### 2026-12-08: Nearby reminders verified and finished (3.3.1)

Finished the verification and remaining gaps left open from 3.3 (whose `v3.3` release workflow
succeeded on 2026-11-29), bumped to **3.3.1** (version code 61):

- **Search support for nearby reminders:** `ReminderMatcher.byPlace` now matches waiting `NEARBY`
  reminders against their chosen kinds and `PlaceKinds` synonyms (requiring every qualifying
  query word to match), and search results show the store icon and `"Reminder near any …"`.
- **Geofence cleanup on delete:** `NoteRepository.deleteNote` and `FolderRepository.deleteFolder`
  now ask `NearbyWatcher` to refresh when a deleted note or folder had a waiting nearby reminder,
  so its watched geofences and cached tile lookups are dropped immediately.
- **UI polish:** `NearbyKindsPicker` now uses context-specific confirm buttons (`Set reminder`
  from the editor, `Save changes` when editing in Reminders, `OK` when changing kinds on the
  Quick Add card). Quick Add falls back to the capitalized kinds (instead of `"Reminder"`) if a
  nearby request has no note text.
- **Verified on `QuickNotes_Test`:** `lintDebug`, 149 JVM unit tests, and all 38 connected device
  tests (`MigrationTest` 1→9 including 8→9, `AppDatabaseTest` kind places/alerts,
  `ReminderSearchTest`, `CenteringVectorsTest`, `SearchQualityTest`) passed. Driven end-to-end in
  light and dark themes: Quick Add, Note Editor (`ErrandGuess`), Reminders edit and `Mark done`,
  Search matching `"drugstore"`, live Overpass tile lookup (138 places cached, 60 rolling
  geofences registered), live geofence notification firing with `Done` and `Not this one` (which
  recorded `skipped=1`), and immediate unwatching upon deleting the last nearby-reminder note.
- Updated `README.md`, `CLAUDE.md` (DB version 9 and Nearby Reminders details) and this file.

### 2026-12-08: v3.4 brainstorm features (branch `v3.4-features`)

Implemented the v3.4 feature set plus Smart Suggestions, Related Notes, Errands Near Me map, and
Nearby/Settings polish, bumping to **3.4** (version code 62, database version 10):

- **Active reminders in the note editor and note cards:** Note cards in folder lists show a subtle
  badge for active reminders (and format checklist items with `☐`/`☑` previews). The note editor
  shows a compact chip bar of waiting reminders for that note, tappable to edit, mark done, or
  delete.
- **Interactive checklists (`Checklist`):** Stored as Markdown-style `- [ ]` / `- [x]` lines inside
  note text so existing search and indexing continue to work unchanged. Toolbar icon toggles between
  interactive checklist view (checkboxes, strike-through, auto-save on toggle, Enter for next item)
  and plain text. Checking off the last item on a note with a waiting nearby reminder offers a
  one-tap `"Mark reminder done"` snackbar.
- **One-tap Directions on nearby alerts (`DirectionsIntent`):** Nearby notifications now include a
  `Directions` button preferring `google.navigation:` with fallbacks to `geo:` and Google Maps web
  directions.
- **Android Share Sheet (`SharedTextParser`):** `MainActivity` accepts `ACTION_SEND` (`text/plain`)
  from other apps. Shared Google Maps URLs (including `maps.app.goo.gl` redirects and `geo:` links)
  extract coordinates and place name and show a one-tap `"Pin <place> on map"` chip in the editor
  that pre-drops the pin in the place picker.
- **Reminder Health Banner (`ReminderHealth`):** Shown on the Reminders Upcoming tab only when a
  waiting reminder is blocked (notifications off, device location off, background location revoked,
  or exact alarms off), with a one-tap `Fix` button opening the matching system settings screen.
- **Smart reminder suggestion pills (`NoteReminderSuggestions`):** Debounced analysis of note title
  and text using `SpokenTime` and `ErrandGuess` offers dismissible one-tap chips (e.g., *"Remind
  tomorrow 9:00 AM?"*, *"Remind near any pharmacy?"*) without opening menus.
- **Zero-cost Related notes (`SemanticRanker.rankRelated`):** Compares the open note's already
  stored passage embeddings against other notes on the search thread (no model inference or network
  calls) and shows up to 4 related note chips at the bottom of the editor.
- **"Errands near me" map (`ErrandsMapFragment`, `ErrandPins`):** Opened from the Reminders toolbar
  map icon. Plots waiting location reminders (with radius circles) and nearby-kind spots with
  Open/Closed status from `OpeningHours`, filter chips (`All`, `Open now`, `Pinned`, `Nearby`), and
  a tap detail card with `Directions`, `Open note`, and `Done`. Reads cached pins on the fast
  database thread so markers appear immediately without waiting behind `NearbyRefreshJob`.
- **Flexible quiet zones & Pause for today (DB v10):** Added `saved_places.mute_nearby`
  (`MIGRATION_9_10`, automatically migrating existing `"Home"` places to muted) so any saved place
  (Home, Work, School) can mute nearby errands via its long-press menu; muted chips display a muted
  bell icon. Added a `"Pause nearby alerts for today"` switch (auto-resumes at next local midnight)
  on Reminders and in Settings.
- **Reverse-geocoded dropped pins (`ReverseGeocoder`):** Tapping a blank spot on the place picker
  map fills in a short street/place name via Android's `Geocoder` with a Photon reverse fallback,
  without overwriting user-typed names.
- **Expanded Settings (`AppSettings`):** Added Appearance, Reminders (short/long snooze lengths,
  default place radius), and Nearby errands (pause for today, quiet window between alerts, nearby
  alert distance) preferences wired into `ReminderNotifier`, `ReminderActionReceiver`,
  `PlacePickerViewModel`, `QuickAddViewModel`, and `NearbyWatcher`.
- **Verified on `QuickNotes_Test`:** `lintDebug` (zero new warnings), 172 JVM unit tests, and 39
  connected device tests (including `MigrationTest` 1→10) passed. Visually verified in light and
  dark themes: Google Maps Share Sheet, note card badges, interactive checklists with auto-complete
  snackbar, active reminder chips, smart suggestions, Related notes strip, Reminder Health Banner
  priority progression, Pause switch, Errands Near Me map, muted saved-place chips, and expanded
  Settings.

### 2026-12-09: Remaining brainstorm features and polish (branch `v3.4-features`, DB v11)

Completed the remaining brainstormed features and under-the-hood improvements on `v3.4-features`
(bumping database to **version 11**, `MIGRATION_10_11`):

- **Place + time window reminders (`TimeWindow`, `TimeWindowPicker`, `SpokenWindow`):** Location
  and nearby reminders can optionally be constrained to active hours (open-ended after/before,
  daytime, or overnight ranges) and days of the week (`Weekdays`, `Weekends`, or custom days).
  Enforced in `ReminderRepository.fire` (location crossings outside the window stay quietly armed)
  and `NearbyPolicy.choose`. Configurable from the place picker, nearby kinds picker, and natural
  language in Quick Add (e.g., *"when I get home after 6pm"*, *"near a pharmacy on weekdays"*).
- **Safer folder and note management + 30-day Trash (`TrashFragment`):**
  - Long-pressing a folder offers **Rename** and a safer **Delete** dialog choosing between
    *"Move notes to Unclassified"* and *"Move notes to Trash"*.
  - Deleting a note moves it to a 30-day Trash (`notes.deleted_at`), suspends its alarms/geofences,
    hides it from lists/search/widgets, and shows an **Undo** snackbar; restoring re-indexes it and
    reschedules its waiting reminders. Expired trash (>30 days) auto-purges at startup.
  - Added **Pin to top** (`notes.pinned`, with pin badge on note cards) and persisted folder **Sort**
    options (*Recently edited*, *Title A–Z*, *Date created*).
- **History actions (`RemindersFragment`):** Added *"Clear history"* in the toolbar menu on the
  History tab and tapping a fired reminder now offers *"Remind again"* (re-opening the time picker,
  pre-filled place picker, or pre-filled nearby kinds picker), *"Open note"*, and *"Remove from
  history"*.
- **Upgraded "Make Note" start tab (`QuickNoteFragment`, `QuickNoteViewModel`):** Added quick
  **Time**, **Place**, and **Nearby** reminder pills and automatic draft persistence across tab
  switches and restarts.
- **Capture from anywhere on Android (`widget/` package, `shortcuts.xml`):** Added launcher app
  shortcuts (*Quick add*, *New note*, *Search*), an Android Quick Settings tile
  (`QuickAddTileService`), a compact **Quick Add** home-screen widget (`QuickAddWidgetProvider`),
  and a scrollable **Upcoming Reminders** home-screen widget (`RemindersWidgetProvider` +
  `RemindersWidgetService`) that refreshes automatically when reminders or notes change.
- **Backup & export/import (`backup/BackupCodec`, `backup/BackupRepository`):** Added a *Backup &
  export* section in Settings using Android SAF to export/import full JSON backups (folders, active
  notes, saved places, reminders with time windows — transactional duplicate-safe merge) and export
  all notes as a folder-structured Markdown `.zip`.
- **Place picker compaction, R8 shrinking & docs:** Collapsed secondary bottom-panel rows in
  `PlacePickerFragment` while the keyboard is open on the place name field; enabled R8 code and
  resource shrinking (`minifyEnabled true`, `shrinkResources true`) with MediaPipe and
  opening-hours keep rules in `app/proguard-rules.pro` (reducing the ARM release APK from ~31 MB to
  27.4 MB); moved project instructions from `CLAUDE.md` to `AGENTS.md` (with `CLAUDE.md` containing
  `@AGENTS.md`).
- **Verified on `QuickNotes_Test`:** 184 JVM unit tests, `lintDebug` (0 errors), `assembleDebug`,
  `assembleRelease` (R8-minified), and all 40 connected device tests (including `MigrationTest`
  1→11) passed. Visually verified in light and dark themes: Home with Trash banner, Trash screen,
  upgraded Make Note tab, pinned note & sort toolbar, time-windowed reminders in Upcoming and Quick
  Add, History tab, Settings Backup & export, and Place Picker expanded vs keyboard-compacted states.

## Decisions and their reasons

| Decision | Reason |
|---|---|
| Stay in Java with XML layouts | The owner judged a move to Kotlin "a bit much without much gain". Room, ViewModel, Navigation and geofencing all work from Java. |
| No import of the old text-file notes | The owner confirmed a fresh start was fine. |
| A map picker for location reminders | The owner's choice over "remind me when I'm back here". |
| A location reminder fires on entering only | So that "remind me when I get home", set at home, waits for the next arrival instead of firing at once. |
| One table for upcoming and fired reminders | A repeating reminder fires many times; one row per occurrence gives history and the next occurrence without a second table. |
| Repeats step from the first occurrence | Keeps "monthly on the 31st" on the 31st after a shorter month, and a daily time fixed across clock changes. |
| Inexact alarm when exact alarms are not allowed | The reminder still fires. The app offers the permission when a reminder is set. |
| The scheduler waits for Play services | A geofence registered from a broadcast could otherwise be lost when the app is frozen. |
| Red app bar, tabs and buttons kept in the polish | They are the app's identity; the polish changed what sits under them. |
| White pages with tinted cards | Off-white pages left a visible seam under the white editor and map panel. |
| A snooze is a new one-off reminder | Keeps "a row is one occurrence": the fired row stays as history, a repeating series is not disturbed, and the snooze shows in Upcoming like any other reminder. |
| A ready-made time doesn't ask about repeating | It is the one-tap path. A repeating reminder goes through "Pick date and time…". |
| One geofence transition per reminder | A place is watched only for the crossing its reminder waits for, so the receiver needs no lookup to tell arriving from leaving. |
| Pull requests for `master` | GitHub has a rule requiring them. One direct push bypassed it by accident on 2026-10-03. |
| Universal Sentence Encoder over EmbeddingGemma | The owner's choice: 6 MB and about 10 ms against 184 MB and about 200 ms. EmbeddingGemma is better and multilingual; `Embedder` and the stored model id allow a switch. |
| MediaPipe despite its usage statistics | The owner accepted them, disclosed. Plain LiteRT would avoid them but means writing the tokenizer. |
| Search built on `reminder-actions` | The owner wanted search as an add-on to everything built so far; this avoids two branches both claiming database version 5. |
| Words and meaning merged by rank, not score | A cosine similarity and a word count aren't on the same scale; reciprocal rank fusion needs only positions. |
| Every passage compared, no vector index | Thousands of 100-number vectors compare faster than the query embeds. |
| Nearby places from OpenStreetMap | The owner's choice: free, no key, shops and schools by name. Google Places needs billing and a key in the APK; the geocoder knows streets but not shops. |
| Nearby places kept by place, not reminder | A repeating reminder continues as new rows at the same place; two notes can share a place. |
| Nearby places looked up within 500 m at most | A 2 km circle in a city holds thousands of places; the nearest say where the place is. |
| Centering vectors from separate calibration texts | Computing them from the evaluation set would have made the measured quality meaningless. |
| Google Places for the picker's search | The owner's choice: results like Google Maps'. Photon (OpenStreetMap) stands in when Google fails, so search works without the API. |
| Search results sorted by distance, Google's included | The owner asked for the nearest options. Photon weighs fame about as much as nearness, and Google put a Walgreens 359 m away last. |
| Saved places keep no radius | How close counts belongs to each reminder; a saved place is only a spot and a name. |
| Quick add reads requests with rules on the phone | The owner's choice: free, offline, private, no download. Common phrasings only; the confirmation card makes a misreading cheap. `CommandReader` allows a model later. |
| Quick add asks before saving | A misheard word should cost a tap, not a wrong reminder. |

## Open items

- Search by meaning is English only; "heart appointment" doesn't find the cardiology note.
  EmbeddingGemma would do better at 184 MB.
- The minimum similarity (0.25) was tuned on the evaluation set; a larger set would give
  firmer numbers.
- Overpass's public servers can be slow or busy; a reminder set while they are down is found
  by place only after a later refresh or app start. Place coverage depends on OpenStreetMap's
  mapping.
- Times in searches are English only, like search by meaning.
- The place picker's map crashed once on the test emulator, inside Google's legacy map
  renderer (`ArrayIndexOutOfBoundsException` in `android.opengl.Matrix.multiplyMV`, no
  app code in the trace). It did not repeat on the same steps. Not seen on a phone.
- **Google Play:** background location must be declared and justified in the Play
  Console before an update with location reminders is approved.
- **Nearby reminders real-world driving test:** verified with mock GPS fixes on an emulator, not
  yet during real driving on a physical phone (geofence lag and heading/speed filtering in real
  traffic).
- Target SDK is 36; SDK 37 exists.

## Ideas discussed but not built

- **An iOS version.** Feasible, but a rewrite in Swift, not a port. iOS shows a local
  notification without running app code, so history and "next occurrence" would need a
  different design. It needs a Mac to build; free options are GitHub's Mac runners
  (build and simulator only). Publishing needs the Apple Developer Program.
- Zoom buttons on the map (offered; the owner was fine without).
- A lighter, white app bar with red as an accent only (offered, not requested).
- Re-activating a fired reminder from History (the owner's wording was unclear; ask).
- More reminder features, suggested 2026-10-03 and not yet chosen: "every N" intervals,
  repeat until a date or a count, nag until done, saved places (Home, Work), a place plus
  a time window, a home-screen widget, clear history, a warning when reminders can't fire.
  A full-screen alarm-style alert was advised against (Play restricts the permission).
- A chat that answers questions about the notes, using search to find the passages to answer
  from. The owner named it as a possible next step after search.

### 2026-12-08 brainstorm (logged for future releases)

**Features:**
- **Interactive checklists inside notes.** Toggleable checkable lines tailored for errands
  (shopping lists, packing lists); checking off the last item on a note with a waiting nearby
  reminder can offer one-tap "Mark reminder done".
- **One-tap "Directions" on nearby alerts + "Errands near me" map.** Add a `Directions` action
  button to nearby reminder notifications to open navigation straight to the matched place, plus
  a map view from the Reminders screen plotting all waiting location and nearby reminders around
  the user with open/closed status.
- **Capture from anywhere on Android.** Android Share Sheet target (`ACTION_SEND`, pre-filling
  the pin if shared from Google Maps), home-screen widgets (upcoming reminders list and one-tap
  voice Quick Add), and launcher app shortcuts / Quick Settings tile (Voice Quick Add, New Note,
  Search).
- **Zero-cost "Related notes" + on-device "Ask My Notes".** Show a "Related notes" strip at the
  bottom of the editor by comparing the current note's existing embeddings against other notes
  (no extra model or network calls). For Q&A over notes, pair the existing hybrid search and
  passage retrieval with on-device Gemini Nano (ML Kit GenAI) on supported phones, or keep a
  single swappable model adapter for an optional cloud model.
- **Smart reminder suggestion pills while typing.** Reuse `ErrandGuess` and `SpokenTime` in the
  note editor to show a subtle one-tap chip (e.g., *"Remind near any pharmacy?"* or *"Remind
  tomorrow 9:00 AM?"*) without opening menus.
- **Place + time window reminders.** Combine location/nearby triggers with a time or day window
  (e.g., *"when I get home after 6 PM"*, *"near a pharmacy on weekdays"*).
- **Backup and export/import.** Local export/import (ZIP of Markdown notes, or full JSON/archive
  backup including folders, saved places, and reminders), laying groundwork for optional Google
  Drive sync later.

**UX refinements:**
- **Show active reminders in the note editor and note cards.** Add a compact reminder chip bar
  inside the note editor (tap to edit or mark done) and a subtle reminder badge on note cards in
  folder lists.
- **Reminder health banner.** Show a warning banner on the Reminders screen only when something
  blocks delivery (background location revoked, location off, exact alarms off, notifications
  off), with a one-tap button to fix it.
- **Upgrade the "Make Note" start tab.** Add quick Time / Place / Nearby reminder pills and
  draft preservation so the home tab can do more than save a plain note.
- **Safer folder and note management.** Rename folders; offer *"Move notes to Unclassified"*
  when deleting a folder; add an Undo snackbar or 30-day Trash instead of permanent immediate
  deletion; add pin-to-top and sort options (recently edited, A–Z, created) in folder note lists.
- **Nearby reminders, history, and Settings polish.**
  - Flexible quiet zones: per-saved-place *"Mute nearby errands here"* toggle (e.g., Work or
    School, beyond just `"Home"`), plus a quick *"Pause nearby alerts for today"* switch.
  - History actions: *"Clear history"* and *"Remind again"* on fired reminders.
  - Auto-name dropped map pins via reverse geocoding instead of showing raw coordinates.
  - Expand Settings (currently theme-only) with customizable snooze lengths, default geofence
    radius, and nearby quiet window / alert radius.

**Under-the-hood cleanup:**
- Compact the place picker's bottom panel while the keyboard is open so more of the map stays
  visible.
- Enable R8 code shrinking (`minifyEnabled true`) with MediaPipe keep rules to shrink the ~31 MB
  release APK.
- Move project instructions from `CLAUDE.md` to `AGENTS.md` (with `CLAUDE.md` holding
  `@AGENTS.md`) to match the `Projects` folder convention.

**Candidate v3.4 bundle:** active reminders in the note editor, interactive checklists (with
nearby auto-complete), one-tap Directions on nearby alerts, Android Share Sheet, and the
Reminder Health Banner.
