# Quick Notes

An Android note-taking app whose notes can remind you of themselves: at a time, on a
schedule, when you arrive at or leave a place, or when you come near a kind of place (optionally
constrained to active hours and days of the week), and that searches notes by meaning on the phone.
Formerly on Google Play as `com.myapp.QuickNotes1`; now distributed as signed APKs on GitHub
releases (see "Releases" in `README.md`).

For what was built, when and why, read `docs/HISTORY.md`. For this computer's paths,
emulators and build commands, read `CLAUDE.local.md` (not committed; may not exist on
another machine).

## Fixed decisions

- **Java and XML layouts.** The owner declined a move to Kotlin or Compose. Do not propose it again.
- **Single activity**, one fragment and view model per screen, wired in `res/navigation/nav_graph.xml`.
- **Material 3**, with the brand red (`@color/app_bar`) kept for the app bar, tabs and buttons in both themes.
- **The old text-file storage is gone** and is not migrated.
- **The applicationId must stay `com.myapp.QuickNotes1`** so Play Store updates apply. The Java package is `com.myapp.quicknotes`.

## Where things are

Everything is under `app/src/main/java/com/myapp/quicknotes`:

| Package | Contents |
|---|---|
| (root) | `QuickNotesApp`, `AppContainer` (builds the database, repositories and reminder classes once), `AppExecutors` (one background thread for database work, one for search, one for the network, one for place search, one for nearby refreshes, results posted to the main thread) |
| `data` | Room: `Folder`, `Note` (with `pinned` and 30-day Trash `deleted_at`), `Reminder` (with optional `TimeWindow`), `TimeWindow`, the search tables `NoteChunk` and `NoteFts` with `SearchDao`, the nearby-place tables `PlaceLookup` and `NearbyPlace` with `PlaceDao`, the nearby-reminder tables `KindLookup`, `KindPlace` and `NearbyAlert` with `KindPlaceDao`, `SavedPlace` (places the user named, with `mute_nearby`), DAOs, one repository per table. `Repeat` and `DaysOfWeek` hold the recurrence arithmetic. Repositories are the only way the UI and receivers touch data. |
| `reminders` | `ReminderScheduler` (alarms and geofences), `NearbyWatcher` (rolling geofences for nearby reminders), `NearbyPolicy` (when a nearby reminder fires, including `TimeWindow` filtering), `NearbyRefreshJob`, `ReminderHealth` (detects blocked delivery), `DirectionsIntent` (navigation intents), `ReminderAlarmReceiver`, `GeofenceReceiver`, `ReminderRestoreReceiver` (reboot, app update, exact-alarm permission change), `ReminderNotifier`, `ReminderActionReceiver` (the notification's Done, snooze, and Not this one buttons), `LocationAccess` |
| `search` | `SearchRepository` (indexing, searching, and zero-cost related notes), `TextChunker`, `UniversalSentenceEncoder` (MediaPipe) behind `Embedder`, `CrashGuardedEmbedder`, `SemanticRanker`, `KeywordScorer`, `TimeQuery` (times in a query), `ReminderMatcher` (reminders by time, place, and nearby kinds), `RankFusion`, `Vectors` |
| `places` | `NearbyPlacesRepository` (what is near a location reminder's place), `KindPlacesRepository` and `KindPlacesParser`/`Tiles` (places of chosen kinds per 0.05° tile for nearby reminders), `ErrandGuess` (suggests kinds from note text), `OpeningHours` (io.leonard evaluator), `OverpassClient` and `OverpassParser` (OpenStreetMap), `PlaceKinds` (map tags to everyday words); `PlaceSearchRepository` (the picker's search box) with `GooglePlacesClient`/`GooglePlacesParser` and `PhotonClient`/`PhotonParser`, `ReverseGeocoder` (names dropped pins), `SharedTextParser` (Google Maps / text Share Sheet parsing), `PlaceSuggestion`, `SearchArea`, `Http` |
| `command` | `CommandReader` (interface) and `RuleCommandReader`: a spoken or typed request to a `Command` (note text, time, place, nearby kinds, and optional `TimeWindow`); `SpokenTime` reads exact times; `SpokenWindow` reads active hours/days alongside places ("after 6pm", "on weekdays", "between 5pm and 8pm") |
| `backup` | `BackupCodec` (pure-Java JSON backup codec and Markdown ZIP exporter) and `BackupRepository` (transactional merge import and SAF export wired from Settings) |
| `widget` | `QuickAddWidgetProvider` (one-tap capture bar), `RemindersWidgetProvider` and `RemindersWidgetService` (scrollable upcoming reminders home-screen widget), `QuickAddTileService` (Android Quick Settings tile) |
| `ui` | `MainActivity` (toolbar, `ACTION_SEND` Share Sheet, launcher shortcuts, widget/tile launch actions) plus `home` (`FoldersFragment` with rename, safe delete, Trash banner; `QuickNoteFragment` with draft persistence and quick reminder pills), `notes` (pin-to-top, sort order, soft-delete + Undo), `trash` (30-day Trash with restore and empty), `editor` (interactive `Checklist`, `NoteReminderSuggestions`, active reminder chips, related notes), `placepicker` (with `TimeWindowPicker` and keyboard-compacted panel), `quickadd`, `reminders` (`RemindersFragment` with health banner, pause toggle, Clear history & Remind again; `ErrandsMapFragment` / `ErrandPins`), `search`, `settings` (`ThemeSettings`, `AppSettings`, backup/export), and shared helpers in `common` (`TimeWindowPicker`, `NearbyKindsPicker`, `ReminderTimePicker`, `ReminderText`, `Formats`) |

## How reminders work

These are the parts that are easy to break without knowing them:

- **A `reminders` row is one occurrence.** When it fires, `fired_at` is set and the row stays as history. A repeating reminder continues as a *new* row for its next occurrence (`Reminder.nextOccurrence`). "Upcoming" is `fired_at IS NULL` (for non-trashed notes); "History" is the rest.
- **A reminder stores its note's id, not the note's text.** The notification reads the note when it fires. Moving a note to Trash cancels its alarms/geofences and hides its reminders from Upcoming, History, Search, and widgets; restoring the note reschedules its waiting reminders. Permanently deleting a note cascades to its reminders.
- **Time reminders** are AlarmManager alarms, exact when the user has allowed it and otherwise inexact (the system may deliver up to an hour late).
- **Location reminders** are Google Play services geofences. Each is watched for one crossing only (`Reminder.getPlaceTrigger`): *entering* the circle for an arriving reminder, *exiting* it for a leaving one. An arriving reminder set while already inside waits for the next arrival. If a `TimeWindow` is set, crossings outside the active hours/days are ignored quietly without consuming or cancelling the geofence.
- **Nearby reminders** (`ReminderType.NEARBY`) fire near any place of the chosen kinds (`place_kinds`) while the user is out and stay waiting until marked done (`ReminderRepository.markNearbyDone`). `NearbyWatcher` watches up to 60 nearest matching places (configurable alert radius, default 300 m) plus an area exit circle via `NearbyRefreshJob`, pulling places per 0.05° tile from OpenStreetMap (kept 30 days). `NearbyPolicy` filters out reminders outside their `TimeWindow`, skipped places ("Not this one"), closed places (`OpeningHours`), places behind a moving user (>9 km/h, outside 70° ahead), places within 150 m of any saved place marked `mute_nearby` (defaulting to true for "Home"), alerts within the configurable quiet window (default 2 hours), and alerts while paused for today (`AppSettings`). Nearby notifications include `Directions`, `Done`, and `Not this one`.
- **Snoozing** a notification adds a new one-off time reminder for the same note (`ReminderRepository.snooze`). The reminder that fired stays in history, and a repeating series carries on untouched.
- **`ReminderScheduler` blocks until Play services answers**, so call it from the background thread only. This keeps a registration made inside a broadcast from being lost when the app is frozen.
- **Alarms and geofences do not survive a reboot or app update.** `ReminderRestoreReceiver` and app start both call `ReminderRepository.rescheduleAll()`.
- **Repeat kinds:** `DAILY`/`WEEKLY`/`MONTHLY`/`YEARLY` step from the *first* occurrence in local time (so "monthly on the 31st" returns to the 31st); `DAYS_OF_WEEK` uses the `repeat_days` set; `EVERY_ARRIVAL` is for location reminders, arriving or leaving.

## How search works

`README.md` ("How search works") explains the design and the measured quality. The parts that are easy to break:

- **Saving or restoring a note indexes it.** `NoteRepository.saveNote` and `restoreNote` hand the note to `SearchRepository.indexNote`, which runs on the search thread. App start calls `indexAllNotes()` for active notes whose passages are missing or were made from other text or another model. Trashed notes (`deleted_at IS NOT NULL`) are excluded from FTS, chunk queries, and reminder search.
- **A stored vector is only comparable with vectors from the same `Embedder.modelId()`.** Change the model id whenever the vectors would change (another model, other centering vectors); every note is then embedded again at the next start.
- **Queries and passages are embedded differently** (`embedQuery`, `embedPassage`). The Universal Sentence Encoder needs a centering vector for each, in `assets/universal_sentence_encoder_centering.json`. They come from `androidTest/assets/search_calibration.txt`, never from the evaluation set; `CenteringVectorsTest` checks them and logs new ones when they go stale.
- **Measure before changing ranking.** `SearchQualityTest` logs hit@1, hit@3 and MRR (tag `SearchQuality`) and fails below floors. `SearchRepository.MIN_SIMILARITY` was chosen from its sweep.
- **The full-text index `notes_fts` is kept up to date by triggers** Room declares; a migration that rebuilds `notes` must recreate them (they are in `AppDatabase.FTS_TRIGGERS`).
- **Search also matches waiting reminders** (`ReminderMatcher`): by the times a query names (`TimeQuery`), by nearby reminders' chosen kinds and synonyms (requiring every qualifying query word to match, ranked with direct reminder matches), and by location reminders' places. A location reminder's place matches by the name the user gave it, a nearby place's name, or a nearby place's kind; a kind only counts within 100 m of the pin and when it accounts for every word of the query (time words aside), and such a match ranks below meaning (`ReminderMatcher.Match.byKindOnly`). `PlaceKinds` synonyms must be other names for the same kind of place, never related topics ("money" for a bank matched every reminder in a city).
- **Nearby places are stored by place, not by reminder** (`PlaceLookup.keyOf`: coordinates and radius), so a repeating reminder's next occurrence keeps them. They are looked up when a location reminder is added or moved (`ReminderRepository`) and, for any missed, at app start, which also drops lookups no waiting reminder uses. Lookups go to OpenStreetMap's Overpass servers on the network thread, one at a time; the main server can take a minute. OpenStreetMap's licence needs the credit shown on the search screen.
- **MediaPipe runs native code.** A crash there can't be caught; `CrashGuardedEmbedder` turns search by meaning off on a device where the first attempt never finished. On the x86_64 test emulator the ARM release build crashes this way under ARM translation; the debug build (x86_64 libraries) works, and the 3.1 release works on a real phone.

## How place search works

- **The picker's search box asks Google's Places API (New)** (autocomplete, then the chosen place's `location` only, which keeps it in the cheapest tier) with `MAP_API_KEY`, sending the app's package and certificate SHA-1 so an Android-restricted key works. A refused key or disabled API (400/403) switches Google off until the app restarts; then, or on any other failure, it asks OpenStreetMap's Photon. Both sources' results are sorted nearest first, because neither's own order is (Google put a Walgreens 359 m away below ones 3 km away).
- **Google bills by session.** The suggestions and the details request share a session token (`PlaceSearchRepository.session`); keep them together, or each keystroke is billed.
- **The results must credit their source** ("Google Maps", or Photon and OpenStreetMap), shown under the list.
- **Saved places** (`saved_places`) are only copied into a reminder when it is set, so renaming or removing one leaves reminders alone. Recent places are read from `reminders` (named location reminders, one per spot) once when the picker opens.

## How quick add works

- **The toolbar's microphone (or launcher shortcut / Quick Settings tile / home-screen widget) opens `QuickAddFragment`**; its text box's microphone starts Android's speech recognizer (`RecognizerIntent`, no audio permission), and typing works the same. Don't start listening when the screen opens: the owner found it too abrupt. The request is read on the phone by `RuleCommandReader`, English only, and shown on a card; nothing is saved until the user confirms.
- **Reading order matters:** the opening ("set me a location reminder", "remind me", "note to self"), then optional place/nearby time windows (`SpokenWindow` when a place/nearby cue is present), then times (`SpokenTime`, which removes the words it used), then a place ("when I get to", "when I leave", "for X" after "location reminder", or "at X" only when X has a capital letter, so "look at the report" stays words). A place said with an arriving or leaving phrase wins over a time. What is left is the note.
- **Add a sentence to `RuleCommandReaderTest` for every phrasing fixed or added.** It runs with a fixed "now" (Tuesday 27 October 2026, 2 pm, New York).
- **A place is found** by a saved place's name, then a recent reminder's place, then place search nearest the user. Home, work, office and school are never searched for; unsaved, they send the user to the map.
- **A different reader** (a language model) can replace `RuleCommandReader` behind `CommandReader`; the owner chose on-phone rules over an online model to keep note text on the phone (2026-10-27).

## Database changes

The database is at **version 11**. Any schema change needs all of:

1. a bumped `version` in `AppDatabase` and a `Migration` added to `create()`;
2. the exported schema file in `app/schemas/` committed (Room writes it on build);
3. a test in `MigrationTest` that builds the previous version from its schema file and opens it with the migrations.

`MigrationTest` builds old databases by hand because Room's `MigrationTestHelper` crashes in this project (a `kotlinx.serialization` version clash).

## Build and test

```
gradlew assembleDebug              # debug APK
gradlew assembleRelease            # R8-minified ARM release APK
gradlew testDebugUnitTest          # JVM tests: recurrence, time windows, commands, backup, search ranking
gradlew connectedDebugAndroidTest  # device tests: database, migrations, search quality
gradlew lintDebug
```

- JDK 17 or newer. AGP 9.4.1, Gradle 9.8.0, compile/target SDK 36, min SDK 26.
- Dependency versions live in `gradle/libs.versions.toml`. MediaPipe stays on 0.10.35: 1.x bundles generative-AI code (about 25 MB of native library per processor type instead of 10), and 0.10.26.1 has no x86_64 build for the emulator.
- Release builds have R8 code shrinking and resource shrinking enabled (`minifyEnabled true`, `shrinkResources true`) with keep rules in `app/proguard-rules.pro`, and include only ARM native libraries (`abiFilters` in `app/build.gradle`), so a release APK can't be checked on the x86_64 emulator except through its ARM translation, where MediaPipe crashes.
- Backing up the emulator's database before device tests (which uninstall the app): run `PRAGMA wal_checkpoint(TRUNCATE)` through `run-as ... sqlite3` first, or recent changes stay in the `-wal` file and are lost.
- The map needs `MAP_API_KEY=...` in `local.properties` (not committed).
- `connectedDebugAndroidTest` runs on **every** connected device and uninstalls the app afterwards. Set `ANDROID_SERIAL` to the device you mean.
- Geofences cannot be tested by setting the emulator's location in its control panel. Feed fixes from a shell; the commands are in `README.md`.

## Secrets

The repository is public. Never commit keystores, API keys or `local.properties`. Release
signing happens in `.github/workflows/release.yml` from repository secrets.

## Working agreements

- **Do not push to `master` directly.** GitHub has a rule that changes go through a pull request. Work on a branch, push it, and open or hand over a pull request.
- The owner has given standing permission to commit and push finished, verified work to branches. Merging into `master` needs to be asked for.
- **Keep idea brainstorming out of this public repo.** Only document what was built, decisions made, and technical open items in `docs/HISTORY.md` — never commit feature wishlists or brainstorm logs.
- **Verify in the running app**, not only with tests: build, install on an emulator, and drive the affected screens in light and dark theme.
- Comments say what the code is for or why it is the way it is, in plain words. Match the surrounding style.
- When a piece of work is finished, add a dated entry to `docs/HISTORY.md` so the next session starts from the same picture.
