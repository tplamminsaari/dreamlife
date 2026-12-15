# Dreamlife — implementation tasks

Source: `docs/CONCEPT.md` (product concept) and `docs/PLAN.md` (architecture and phased plan).

Each task below becomes one ticket in the GitHub Project "Dream Life". Tickets are written so an AI agent can start directly: every ticket names its goal, source sections, concrete steps and acceptance criteria. Work each ticket per `AGENTS.md`: branch `feature/<issue-number>-<slug>`, push, PR, reviewer subagent loop.

Order matters where noted: tasks marked "depends on" need the earlier ticket merged first.

---

## Task 1 — Project scaffold and CI

- **Goal**: Create the Android project skeleton so features can be built on it.
- **Source**: `docs/PLAN.md` §2, §5 phase 1; `docs/CONCEPT.md` "App navigation" / "UI style" / "Technical requirements".
- **Steps**:
  - Gradle with Kotlin DSL + `gradle/libs.versions.toml` version catalog; `app` module, minSdk 29, target latest stable, Kotlin, Compose BOM.
  - Jetpack Compose + Material 3 theme: light/dark, muted pastel accent palette, 16–24 dp radii, M3 type scale, transparent system bars with scrims.
  - Single-activity app with Navigation Compose: three placeholder destinations (Visionboard default, Journaling, YouTube), bottom navigation bar on phones and navigation rail on tablets/foldables via `WindowSizeClass`.
  - No `screenOrientation` lock — app must adapt to portrait/landscape dynamically.
  - GitHub Actions workflow: lint, unit tests, `assembleDebug` on pull requests.
- **Acceptance**: `./gradlew assembleDebug` and `./gradlew test` pass locally; app launches to an empty visionboard; switching emulator to landscape/tablet shows the navigation rail; CI is green on the PR.

## Task 2 — Data layer: Room schema and repositories (depends on Task 1)

- **Goal**: Local persistence for all views with UUID-keyed entities.
- **Source**: `docs/PLAN.md` §3 data model; `docs/CONCEPT.md` "Data storage".
- **Steps**:
  - Room database v1 with entities `BoardItem` (type IMAGE/SHAPE/STAMP/TEXT, sourceUri or text, offsetX/Y, rotation, scale, UUID id), `JournalEntry` (UUID id, text, createdAt), `YoutubeChannel` (UUID id, channelId, title), `CachedVideo` (UUID id, channelId, videoId, title, thumbnailUrl, publishedAt).
  - DAOs + repositories (`BoardRepository`, `JournalRepository`, `ChannelsRepository`) as the only gateway to the DB; ViewModels consume repositories.
  - Instrumented Room tests for CRUD of each entity.
- **Acceptance**: repositories expose CRUD + Flow of all entities; instrumented tests pass (`./gradlew connectedDebugAndroidTest` on an emulator, or Robolectric equivalent); no destructive migration fallback.

## Task 3 — Data layer: Google Drive export/import (depends on Task 2)

- **Goal**: Export all data to Google Drive as one JSON file; import it back with upsert-by-ID semantics.
- **Source**: `docs/CONCEPT.md` "Data storage"; `docs/PLAN.md` §3 export/import flow.
- **Steps**:
  - Google Sign-In via Credential Manager, Drive API v3 with `drive.file` scope (no app verification needed).
  - Export: read all entities, serialize to a versioned JSON envelope, upload as `dreamlife-export.json`.
  - Import: download the file, parse, upsert each object by UUID id (overwrite existing, insert new).
  - UI entry points live in the top-app-bar overflow menu (per concept); keep menu structure, wire actions here.
  - Unit tests for serialization round-trip and upsert-by-ID logic.
- **Acceptance**: export creates the JSON in the user's Drive; import after modifying data restores exactly, with no duplicates (verify by counts per entity); tests pass.

## Task 4 — Visionboard: pannable/zoomable canvas and item interactions (depends on Task 2)

- **Goal**: The core visionboard canvas where items can be panned, zoomed, moved, rotated, scaled.
- **Source**: `docs/CONCEPT.md` "Visionboard"; `docs/PLAN.md` §4.
- **Steps**:
  - Full-screen canvas with whole-board pan/zoom (Compose `detectTransformGestures`/`transformable`) and auto-hiding top app bar while panning.
  - `BoardItem`s rendered with their own offset/rotation/scale; gestures to move/rotate/zoom individual items; changes persisted via `BoardRepository`.
  - Selection state + delete item.
- **Acceptance**: board pans/zooms smoothly; items can be moved/rotated/scaled and the state survives app restart; unit/UI tests for gesture math and persistence.

## Task 5 — Visionboard: content sources (depends on Task 4)

- **Goal**: Ways to add content to the board.
- **Source**: `docs/CONCEPT.md` "Visionboard".
- **Steps**:
  - Add image from gallery via Android Photo Picker (no storage permission); persist the picked URI.
  - "Generate with Gemini": launch the Gemini app via `Intent` so the user can generate an image there, then re-enter the app to pick it (document the flow in code comments).
  - Pin predefined shapes and stamps (bundled vector assets) and text elements; text elements rotate like other items; simple text editing dialog.
  - Top app bar actions for all of the above (auto-hides while panning).
- **Acceptance**: each content type can be pinned, edited and persisted; works across restart; UI test for pinning a text element.

## Task 6 — Journaling view (depends on Task 2)

- **Goal**: Journal cards with day/week modes, calendar navigation and a simple editor.
- **Source**: `docs/CONCEPT.md` "Journaling".
- **Steps**:
  - `HorizontalPager` of journal cards; day mode = full-text card with vertical scroll, swipe switches days, card shows creation date/time; week mode = all cards of the week zoomed out, tap zooms into day view, swipe changes week, skipping weeks with no entries (1–7 cards visible).
  - Calendar button → Material 3 `DatePicker`, jumps to the selected day/week depending on active mode.
  - FAB creates a new entry; editor allows text + emojis.
  - Persist via `JournalRepository`.
- **Acceptance**: entries can be created, browsed by day/week, jumped to via calendar; empty-week skipping works; state survives restart; UI tests for day/week switching.

## Task 7 — YouTube channels view (depends on Task 2)

- **Goal**: Track latest videos from user-added YouTube channels.
- **Source**: `docs/CONCEPT.md` "YouTube channels"; `docs/PLAN.md` §3 YouTube flow.
- **Steps**:
  - Add-channel UI in the top app bar (accept channel URL or ID, resolve to channelId/title).
  - WorkManager periodic worker (~24 h) fetching `https://www.youtube.com/feeds/videos.xml?channel_id=<id>` per channel; cache videos published within the last 7 days as `CachedVideo`.
  - Video list per added channels; tapping a video opens the YouTube app via `Intent` with the watch URL.
- **Acceptance**: adding a channel stores it; worker caches the past week of videos; list shows them; tap opens YouTube app; unit test for RSS parsing with a sample feed.

## Task 8 — App shell polish (depends on Tasks 3, 6, 7)

- **Goal**: Wire the shared chrome and finish cross-cutting concerns.
- **Source**: `docs/CONCEPT.md` "App navigation"; `docs/PLAN.md` §5 phase 6.
- **Steps**:
  - Overflow menu in each top app bar with export/import (Task 3) and settings.
  - Soft springy Material motion for transitions; verify portrait/landscape on phone + tablet sizes; accessibility (content descriptions, touch targets).
- **Acceptance**: export/import reachable from the UI; layout adapts to orientation and large screens; motion consistent; no a11y lint errors.

## Task 9 — UI tests for main flows (depends on Tasks 4–7)

- **Goal**: Compose UI tests covering the main user flows.
- **Source**: `docs/PLAN.md` §5 phase 6.
- **Steps**:
  - UI tests: pin + move a visionboard item; create a journal entry and find it in week mode; add a (mocked) channel and see cached videos; export/import round-trip with a fake repository.
  - Wire into CI (Task 1 workflow) — at minimum unit tests; instrumented UI tests documented with the emulator command.
- **Acceptance**: `./gradlew test` covers view-model/repository logic; UI tests documented and runnable via `./gradlew connectedDebugAndroidTest`.
