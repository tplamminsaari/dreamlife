# Dreamlife — Implementation Plan & Architecture

Input: `docs/CONCEPT.md`. This document defines the technical architecture, the phased implementation plan and the development tooling for Dreamlife, an Android vision-board app.

## 1. Product summary

Dreamlife is an Android app for planning and daydreaming your dream life. It has three top-level views:

- **Visionboard** — a freely pannable/zoomable canvas where the user pins images (from gallery or generated via the Gemini app), predefined shapes, stamps and text elements; items can be moved, rotated and zoomed.
- **Journaling** — horizontally swipeable cards with day and week modes plus a calendar picker; a simple text editor with emoji support; a floating action button creates new entries.
- **YouTube** — a list of the latest videos (past week) from user-added channels; tapping a video opens the YouTube app.

All data is stored locally on the phone. The user can export all data to Google Drive and import it back; every object has a unique ID so imports overwrite existing data instead of duplicating it.

## 2. Tech stack and development tools

| Area | Choice | Notes |
|---|---|---|
| Language | Kotlin | per concept |
| UI toolkit | Jetpack Compose with Material 3 | M3 type scale, soft surfaces, 16–24 dp radii, pastel accent palette, light + dark theme, springy Material motion |
| Min / target SDK | minSdk 29 (Android 10), target latest stable | per concept; app must switch dynamically between portrait and landscape |
| Architecture | MVVM + Repository, single-Activity | ViewModels per screen, repositories as the only gateway to data |
| Navigation | Navigation Compose | bottom navigation bar on phones, navigation rail on tablets/foldables via `WindowSizeClass`; each destination has its own top app bar |
| Local storage | Room (SQLite) via KSP | entities carry a UUID so export/import can upsert by ID |
| Background work | WorkManager | periodic check for new YouTube videos |
| Image picking | Android Photo Picker | no storage permission needed |
| Image generation | Intent to the Gemini app | per concept |
| Google Drive | Drive API v3 REST + play-services AuthorizationClient (drive.file scope) | export = upload one JSON file, import = download + upsert by ID. Deviation from the original Credential Manager plan: its google-id library was unresolvable in the build environment (see #10/#20) |
| DI | Manual (simple factory in `App`/`Application`) | keep it dependency-free; revisit Hilt only if the graph grows |
| Testing | JUnit 5 (unit tests), JUnit 4 (`AndroidJUnit4`) for instrumented Room/Compose UI tests — JUnit 5 needs an extra plugin on device | plus Robolectric if view-model tests need Android framework |
| CI | GitHub Actions | lint, unit tests, `assembleDebug` on every PR |
| Dev environment | Android Studio (latest stable), JDK 17, Gradle Kotlin DSL + version catalog, Android Emulator | test on emulator and a physical device, both orientations |
| Collaboration | Git + GitHub; task board in GitHub Projects; PR per task on `feature/<task-id>` branches (see `AGENTS.md`) | agent-labeled tasks are worked with Mistral Vibe, reviewed by the project-local `reviewer` subagent (`.vibe/agents/reviewer.toml`) |

## 3. Architecture

Layered MVVM, package-by-feature inside a single `app` module (split into feature modules later if build times suffer):

```
ui/            Composables, screens, navigation graph, theme
viewmodel/     Screen-level ViewModels (StateFlow UI state)
repository/    Repositories — single gateway to data, per feature
local/         Room: entities, DAOs, database, migrations
data/          Models with UUID ids, JSON (de)serialization for export/import
remote/        YouTube RSS fetch + Drive API client
work/          WorkManager workers
```

```mermaid
flowchart TB
  subgraph UI["UI layer (Compose)"]
    NAV["Single Activity + Navigation Compose"]
    VB["Visionboard screen"]
    JR["Journaling screen"]
    YT["YouTube screen"]
  end
  subgraph VM["ViewModel layer"]
    VBM["VisionboardViewModel"]
    JRM["JournalingViewModel"]
    YTM["YouTubeViewModel"]
  end
  subgraph DOM["Domain / data layer"]
    BR["BoardRepository"]
    JR2["JournalRepository"]
    CR["ChannelsRepository"]
    DB[("Room / SQLite")]
    EXP["Export/Import (JSON via Drive)"]
    RSS["YouTube RSS fetch"]
    WM["WorkManager"]
  end
  NAV --> VB & JR & YT
  VB --> VBM
  JR --> JRM
  YT --> YTM
  VBM --> BR
  JRM --> JR2
  YTM --> CR
  BR --> DB
  JR2 --> DB
  CR --> DB
  BR & JR2 & CR --> EXP
  YTM --> WM --> RSS
```

### Navigation structure

```mermaid
flowchart LR
  A[App start] --> B{Bottom nav / rail}
  B --> VB[Visionboard - default landing]
  B --> JR[Journaling]
  B --> YT[YouTube]
  VB --- T1[Top app bar: add image, Gemini, pin shape/stamp/text - auto-hides while panning]
  JR --- T2[Top app bar: day/week toggle, calendar]
  YT --- T3[Top app bar: add channel]
  VB & JR & YT --- OV[Overflow: export/import to Drive, settings]
```

### Data model

Every entity has a UUID `id` so a Drive import overwrites matching local objects.

```mermaid
classDiagram
  class BoardItem {
    +UUID id
    +Type type  // IMAGE, SHAPE, STAMP, TEXT
    +String sourceUri or text
    +Float offsetX, offsetY
    +Float rotation
    +Float scale
    +Float zIndex
  }
  class JournalEntry {
    +UUID id
    +String text
    +Long createdAt
  }
  class YoutubeChannel {
    +UUID id
    +String channelId
    +String title
  }
  class CachedVideo {
    +UUID id
    +String channelId
    +String videoId
    +String title
    +String thumbnailUrl
    +Long publishedAt
  }
  YoutubeChannel "1" --> "*" CachedVideo
```

### Export / import flow

```mermaid
sequenceDiagram
  participant U as User
  participant A as App
  participant D as Room DB
  participant G as Google Drive
  U->>A: Export
  A->>D: Read all entities
  D-->>A: Entities
  A->>A: Serialize to JSON (versioned envelope)
  A->>G: Upload dreamlife-export.json
  U->>A: Import
  A->>G: Download dreamlife-export.json
  G-->>A: JSON
  A->>A: Parse, upsert each object by UUID id
  A->>D: Insert/replace
```

### YouTube check flow

```mermaid
sequenceDiagram
  participant WM as WorkManager (periodic ~24h)
  participant R as ChannelsRepository
  participant Y as YouTube RSS feeds
  participant D as Room DB
  WM->>R: Get added channels
  R->>Y: GET youtube.com/feeds/videos.xml?channel_id=... per channel
  Y-->>R: Latest videos (RSS, no API key needed)
  R->>D: Cache videos published within the last 7 days
  R-->>WM: Done
```

## 4. Feature notes

- **Visionboard**: custom canvas using `detectTransformGestures`/`transformable` for pan/zoom of the whole board; each item is drawn with its own offset/rotation/scale. Gallery images via Photo Picker; Gemini via `Intent`; shapes/stamps are bundled vector assets; text items are editable composables.
- **Journaling**: `HorizontalPager` over cards. Day mode = full-text card, vertical scroll, swipe switches days. Week mode = all cards of the week zoomed out, tap zooms into day view, swipe changes week, skipping empty weeks. Calendar via Material 3 `DatePicker`. New entries via FAB. Editor: plain text + emoji keyboard.
- **YouTube**: add channel by URL/ID; WorkManager fetches the channel RSS feed and caches the past week of videos; tapping a video fires an `Intent` with the watch URL to open the YouTube app.
- **Orientation**: single activity handles configuration changes; layouts adapt via `WindowSizeClass`; no `screenOrientation` lock.

## 5. Implementation plan

One PR per phase on a `feature/<task-id>` branch, per `AGENTS.md`:

1. **Scaffold** — Gradle KTS + version catalog, Compose BOM, Material 3 theme (light/dark, pastel), single activity, Navigation Compose with three placeholder destinations, bottom nav / rail switching, GitHub Actions CI (lint, unit tests, assembleDebug).
2. **Data layer** — Room entities/DAOs/migrations for `BoardItem`, `JournalEntry`, `YoutubeChannel`, `CachedVideo`; repositories; JSON export/import with Google Sign-In + Drive API; upsert-by-ID semantics; unit + instrumented tests.
3. **Visionboard** — gesture canvas, board-item CRUD, photo picker, Gemini intent, shapes/stamps/text items.
4. **Journaling** — pager with day/week modes, calendar picker, FAB, simple emoji-capable editor.
5. **YouTube** — add-channel UI, WorkManager RSS fetch with 7-day cache, video list, open-in-YouTube intent.
6. **Polish** — portrait/landscape verification, motion, overflow menu (export/import/settings), accessibility, end-to-end UI tests.

## 6. Risks & open questions

- Google Drive scope/consent for a personal project: needs a verified app or test-user setup if using sensitive scopes; prefer `drive.file` (files created by the app) to avoid verification.
- RSS feed gives channel uploads without an API key, but rate limits and feed latency (~minutes) should be accepted.
- Room schema migrations start at version 1; migration strategy = incremental migrations, no destructive fallback until release.
