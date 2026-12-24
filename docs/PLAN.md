# PLAN.md — Nubmark

> **Nubmark — Every build leaves a mark.**\
> Android app for collecting, documenting, and building Gunpla / plastic model kits.\
> **Application ID:** `id.my.chromazone.nubmark`\
> **Product approach:** local-first Android application, followed by an **optional Flask-powered cloud account, backup, and synchronization service**.\
> **Team:** one developer, part-time. **Document status:** Local MVP features are complete; device testing and the Play release remain.

Status: `[ ]` todo · `[~]` in progress · `[x]` done

**Related references:** `DESIGN.md` (approved UI design) and `AGENTS.md` (contributor and coding rules). The approved design is **light, clean, white with restrained blue accents**, not the dark sci-fi concept. Figma: [Nubmark](https://www.figma.com/design/bFClgupa4BKpWsVHin7Yj5/Nubmark?node-id=0-1).

---

## 1. Product Vision and Problems

Nubmark helps Gunpla hobbyists answer: *What do I own, what should I build next, how far along is this build, and how much have I spent?*

Problems:
- **Backlog / pile of shame:** owned-but-unbuilt kits are hard to track.
- **Duplicate purchases:** it is easy to forget what is already owned or wishlisted.
- **Lost build history:** progress notes and photos are scattered across the gallery.
- **Unknown cost:** kit purchases, paint, tools, and finishing supplies add up.
- **Unknown effort:** builders cannot easily see how long their kits took to assemble.
- **Device loss (cloud phase):** a single-device collection can be lost without backups.

Differentiators:
1. Gunpla-aware lifecycle: **Wishlist → Backlog → Building → Completed**.
2. Per-kit stage checklist, build journal, photo gallery, and session timer.
3. **Useful without an account or connection**; local Room data remains the Android source of truth.
4. Clean, image-first library and meaningful statistics.
5. **Optional cloud sync** through a self-hosted Flask REST API, without making login a prerequisite for core features.

---

## 2. Delivery Strategy and Scope

### 2.1 Two delivery milestones

| Milestone | What ships | Backend needed? |
|---|---|---|
| **A — Local MVP** | Full Android collection tracker, status workflow, photos, checklist, journal, timer, costs, basic stats, local ZIP backup | **No**. All core features work completely offline. |
| **B — Cloud Beta** | Flask API + PostgreSQL, optional account, authenticated cloud backup/sync, multi-device recovery, photo upload/download | **Yes**. Account and internet required **only** for these optional cloud features. |

Both milestones are part of this plan. Milestone B is a **planned implementation phase**, not a hypothetical future idea. Do not couple Milestone A UI/domain behavior to server availability.

### 2.2 Feature priorities

| Priority | Scope |
|---|---|
| **P0 / Local MVP** | Kit CRUD; Wishlist/Backlog/Building/Completed; collection grid, search and filters; Home; Kit Detail; editable build stages and progress; dated build log/notes; kit photos; build timer/sessions; expense ledger; basic stats; local ZIP backup/restore; Profile/Settings; accessibility/empty states |
| **P1 / Cloud Beta** | Flask REST API; PostgreSQL; user authentication; per-user authorization; cloud persistence for kits/stages/logs/sessions/expenses; photo storage; offline write queue; sync and conflict handling; account connection and sign out; deployment and monitoring |
| **P2 / Enhancements** | Advanced statistics, widget, CSV export, dark mode, dynamic color, barcode prefill, paint/tool inventory, shareable build cards |
| **Later** | Community features, licensed online kit catalog, social sharing, cross-platform clients |

### 2.3 Explicit non-goals

- No **mandatory** login, network dependency, or paywall for collection tracking.
- No official Bandai/Gundam branding, unauthorized copyrighted photo bundles, or scraping without rights.
- No community feeds, marketplace, or third-party kit catalog for the two milestones.
- No tablet-specific or foldable-optimized UX in the first release (layouts must remain usable).
- No Android foreground service merely to keep a ticking timer in memory.

### 2.4 Product decisions already made

| Topic | Decision |
|---|---|
| Name | **Nubmark**; tagline **Every build leaves a mark.** |
| Package | `id.my.chromazone.nubmark` |
| UI | `DESIGN.md`: Material 3, light background, muted blue accents, kit photography first |
| Navigation | **Home · Collection · Wishlist · Builds · Profile** (five bottom tabs) |
| Default locale | English UI; Indonesian translation in resources where feasible |
| `minSdk` | API 26; `targetSdk` latest stable compatible with dependencies at implementation time |
| Local data | Room, DataStore, app-internal photo files; **no network required** |
| Server | Python + Flask; PostgreSQL; isolated `backend/` service |
| Cloud opt-in | Local data can exist indefinitely without an account; first upload requires explicit consent |
| Cost | Store money as integer **IDR rupiah** (`Long` on Android, integer/bigint on server), never floating point |
| Record IDs | Generate stable **UUIDs on-device** to support offline creation and eventual sync |
| Kit entry | Manual entry with local autocomplete. No dependency on an unverified official kit API |

---

## 3. User Journeys and Status Rules

```text
First launch ──> Home (empty state) ──> Add kit ──> Wishlist / Backlog
                                                           │
Wishlist ── purchase ──> Backlog ── start build ──> Building ── finish ──> Completed
                                           │                   │
                                      pause/reopen         Photos, stages,
                                           │               journal, sessions
                                           └──── Backlog ◀───────┘

Optional after local use:
Profile ──> Cloud Sync ──> Sign up / Sign in ──> Confirm upload/merge
                                              ──> background synchronization
```

| Transition | Required behavior |
|---|---|
| Wishlist → Backlog | Offer optional purchase amount, store and purchase date; add one `KIT` expense **if a purchase amount is entered**. Do not count wishlisted items as owned. |
| Backlog → Building | Set `startedAt` if not already set, initialize default applicable stage checklist if needed, optionally start timer. |
| Building → Backlog | Pause any active timer; preserve history and checklist. |
| Building → Completed | Stop/finalize active timer, set `completedAt`, offer final photo/rating; no photo/rating required. |
| Completed → Building | Reopen the build and clear `completedAt`; preserve sessions and photos. |

- Status mutations happen in use cases and are covered by tests.
- A user may edit/skips stages; **marking all stages complete suggests, but does not automatically perform, status completion**.
- If a wishlist item is bought, it moves to `Backlog` and its purchase expense is recorded once.

---

## 4. UI and Information Architecture

`DESIGN.md` is authoritative for colors, fonts, spacing, component styling, and UX states. Build the following navigation **instead of** the older four-tab Collection/Wishlist/Statistics/Settings layout.

```text
Nubmark
├── Home
│   ├── Collection totals (owned only)
│   ├── At a Glance / basic statistics
│   ├── Quick Access
│   └── Recently Updated
├── Collection
│   ├── Search / status chips / grade filters / sort
│   ├── Add / Edit Kit
│   └── Kit Detail
│       ├── Overview
│       ├── Build Log / Sessions
│       ├── Photos
│       └── Notes / Costs
├── Wishlist
│   └── Add / Edit / Purchase (move to Backlog)
├── Builds
│   ├── Active builds
│   ├── Build Progress / Stage Checklist
│   └── Timer / Session history
└── Profile
    ├── Statistics
    ├── Settings / Local Backup & Restore
    ├── Cloud Sync (only after backend phase)
    └── About
```

### Primary screen acceptance criteria

- **Home:** accurate owned-kit counts and recent activity; no fake sample values when data is empty.
- **Collection:** image-first two-column grid where width permits; grade/status/search filters combine correctly.
- **Kit Detail:** image gallery, metadata, progress, tabs for log/photos/notes, and appropriate status actions.
- **Builds:** active build list, progress ring based on real stage completion, editable checklist, and timer entry.
- **Wishlist:** separate from owned kit totals, with a clear **Move to Collection** action.
- **Profile:** statistics, preferences, backup/restore, then optional account/sync settings in Cloud Beta.
- **Shared:** loading/empty/error states, image fallbacks, 48dp touch targets, font scaling, accessibility labels, and responsive safe areas.

---

## 5. Android Architecture and Stack

| Layer | Choice |
|---|---|
| UI | Kotlin + Jetpack Compose + Material 3 |
| State | MVVM, UDF (`UiState`, `UiEvent`, `UiEffect`) |
| Navigation | Navigation Compose with type-safe destinations |
| Injection | Hilt |
| Local DB | Room + KSP + Flow; exported migrations |
| Settings / active timer | DataStore |
| Media | Android Photo Picker; Coil; CameraX optional |
| Async | Kotlin Coroutines + Flow |
| Time | Injected Clock; timestamps are the truth |
| Graphs | Custom Compose Canvas initially; evaluate Vico only if needed |
| Local backup | ZIP with JSON manifest and photo files; Storage Access Framework |
| **Cloud Beta only** | Retrofit/OkHttp, kotlinx.serialization, WorkManager, secure token storage backed by Android Keystore |
| Tests | JUnit, Turbine, Room in-memory, Compose UI tests, integration tests |
| Build | Gradle Kotlin DSL + `libs.versions.toml` |

**Android read/write path (Cloud Beta):**

```text
Compose UI → ViewModel → Use Case → Repository → Room / internal photos
                                       │
                                       └─ persistent outbox + WorkManager
                                                ↓ (when online)
                                         Flask REST API → PostgreSQL / object storage
                                                ↓
                                          merge changes → Room → UI
```

- UI reads from Room **even while online**; no direct API calls from composables.
- Local writes succeed immediately and enqueue a durable outbox operation when an account is connected.
- Background sync is best-effort and retryable; no screen should be blocked on network availability.

### Repository layout (one repo, two runnable projects)

```text
nubmark/
├── android/                     # Android Studio / Gradle project
│   ├── app/src/main/java/id/my/chromazone/nubmark/
│   │   ├── core/{design,navigation,ui,util}/
│   │   ├── data/{local,remote,repository,storage,sync}/
│   │   ├── domain/{model,usecase}/
│   │   ├── feature/{home,collection,kitdetail,kitform,wishlist,builds,profile}/
│   │   ├── timer/
│   │   └── di/
│   └── gradle/libs.versions.toml
├── backend/                     # Flask / Python service
│   ├── app/{api,auth,models,schemas,services,storage,extensions}/
│   ├── migrations/
│   ├── tests/
│   ├── pyproject.toml
│   ├── wsgi.py
│   └── Dockerfile
├── docs/                        # API specification, architectural notes
├── PLAN.md
├── AGENTS.md
├── DESIGN.md
└── README.md
```

If the Android app already exists at repository root, **do not move it solely to match this proposed tree**. Adopt the structure incrementally, document actual command locations, and avoid unrelated changes.

---

## 6. Local Domain and Data Model

### 6.1 Entities

Use immutable domain models and explicit Room entities. The following is a **logical schema**, not a paste-ready Room class. UUID strings are generated on the client at creation.

| Entity | Core fields / notes |
|---|---|
| `Kit` | `id UUID`, name, grade, series?, scale?, status, targetPrice?, rating?, notes?, startedAt?, completedAt?, coverPhotoId?, `createdAt`, `updatedAt`, `deletedAt?` |
| `BuildStage` | `id UUID`, kitId FK, name, order, `state` (`TODO`, `DONE`, `SKIPPED`), completedAt?, timestamps |
| `BuildLogEntry` | `id UUID`, kitId FK, loggedAt, title?, body, timestamps |
| `BuildSession` | `id UUID`, kitId FK, startedAt, endedAt, durationMs, note?, timestamps |
| `KitPhoto` | `id UUID`, kitId FK, type (`BOX`, `WIP`, `FINAL`), relativeLocalPath, thumbnailRelativePath, captureDate?, timestamps; remote object info kept in separate sync metadata |
| `Expense` | `id UUID`, kitId? FK, category (`KIT`, `PAINT`, `TOOL`, `OTHER`), amount IDR integer, date, shop?, note?, timestamps |
| `OutboxOperation` | Cloud Beta only: unique operation UUID, entity type, record UUID, operation, payload/version, queuedAt, attempt state |
| `SyncMetadata` | Cloud Beta only: record UUID, last known server version, upload/download state, last cursor |

**Grade values:** `SD`, `EG`, `HG`, `RG`, `MG`, `PG`, `MGSD`, `OTHER` (support free-text model line if needed). **IDs and references use UUIDs** from the start to avoid a later local-ID/server-ID migration.

### 6.2 Critical consistency rules

- **Money has one source of truth: `Expense`.** Kit purchase prices are `Expense(category = KIT, kitId = ...)`. The form may show “Price paid” but must create/update the corresponding purchase expense, not a duplicate `Kit.pricePaid` field.
- `kitCost = SUM(Expense.amount WHERE kitId = kit.id)`; `overallSpend = SUM(Expense.amount)` including general tools. Shared supplies without a specific kit keep `kitId = null`.
- `totalBuildMs = SUM(BuildSession.durationMs)`. **An active, unfinished timer is not counted as a finished session** until stopped (optional live UI preview is separate).
- `applicableStages = stages where state != SKIPPED`; `progressPercent = round(100 * done / applicableCount)` when count > 0, otherwise `0`. A skipped stage is excluded from numerator and denominator.
- Wishlist records are excluded from owned collection totals and owned-kit grade distribution.
- Status transitions and timestamp changes must be atomic with corresponding local writes.
- Room foreign keys: stage/log/session/photo → kit `CASCADE`; expenses linked to a deleted kit may be retained as general expenses (`SET NULL`) with an explicit user-facing delete option.
- Index foreign keys plus frequent filter columns (`Kit.status`, `Kit.grade`, `updatedAt`). Export schemas and test migrations; never use destructive release migrations.
- Use `deletedAt` tombstones for **synced records** so deletion can propagate; permanent cleanup only after synchronization and retention policies.

### 6.3 Default build stages

1. Unboxing & Prep
2. Frame / Inner Build
3. Armor Assembly
4. Weapons & Equipment
5. Detailing (Panel Line / Decals)
6. Topcoat & Finish
7. Final Photos

Template stages may be renamed, reordered, marked skipped, or removed where they do not apply. Preserve meaningful progress after edits; do not assume every kit has an inner frame or topcoat.

---

## 7. Timer, Photos, and Backup

### 7.1 Timer

Persist local timer state (`kitId`, accumulated duration, resume timestamps, running flag) in DataStore. A monotonic clock (`SystemClock.elapsedRealtime`) is preferred for active measurement within a boot; keep wall-clock timestamps for display and recovery. The UI refresh interval is **display-only**.

- Start, pause, resume, stop; only one active timer in the Local MVP.
- Finishing a session saves a `BuildSession` and clears persisted active state.
- After process death, recover from persisted timestamps; an OS notification is **not** the timer engine.
- After reboot or a significant clock change, recover conservatively: **pause for review and allow the user to adjust duration**. Do not promise uninterrupted precise timing across power-off.
- A persistent/ongoing notification and actions are best-effort subject to Android restrictions and permission; timer must work if `POST_NOTIFICATIONS` is denied.
- Do not add a foreground service for the Local MVP unless a newly established product requirement warrants it and platform rules are reviewed.

### 7.2 Photos

- Use Android Photo Picker (no broad library permission). Optional camera capture through CameraX.
- Copy into app-internal storage, normalize orientation, strip unwanted location EXIF metadata, compress to ~1600px long edge, and generate ~400px thumbnails.
- Store **relative paths** locally. Render thumbnails in lists/grids; never decode full-sized files there.
- When a kit/photo is deleted, coordinate DB and file cleanup with a recoverable/idempotent strategy; a database transaction does **not** make filesystem deletion atomic.
- In Cloud Beta, upload photo bytes separately from metadata and keep local thumbnails working while uploads are pending.

### 7.3 Local ZIP backup / restore

- ZIP manifest (`schemaVersion`, `exportedAt`, checksums), JSON records and `photos/`.
- Validate schema, sizes, IDs, references, and checksums before applying a restore; prevent ZIP path traversal and oversized entries.
- Stage files in a temporary directory, restore data transactionally, and finalize file swap with a recovery journal/rollback. **A Room transaction alone cannot guarantee atomic file+database restoration.**
- Local backup is available without an account, even once Cloud Beta exists.
- First release supports **Replace all** after explicit confirmation; merge restore can be deferred.

Profile → Local backup exports the versioned manifest, JSON records, and private
JPEG pairs through Android's local document picker. Restore validates each path,
checksum, size, ID, and reference before showing the replacement confirmation.
Active timer state stays in DataStore. Finish an active timer before restoring.

Restore publishes verified files for new photo IDs and reuses matching existing
files. A different file under an existing photo ID stops replacement before any
data changes. Room replaces the records in one transaction. The recovery marker
in the app's no-backup directory lets startup remove unreferenced files and
staged data after an interruption.

The legacy rules exclude all app data from Android Auto Backup on API 26–30.
On Android 12 and newer, cloud backup excludes the same data and Android
device transfer allows only `databases/nubmark.db` with its SQLite companions
and `files/kit-photos/`. The active DataStore timer at
`files/datastore/nubmark_timer.preferences_pb` stays on the source device.
[Android backup rules](https://developer.android.com/identity/data/autobackup)

---

## 8. Flask Backend — Architecture and Responsibilities

### 8.1 Why Flask exists

The backend enables **optional cloud backup and synchronization**, not local CRUD. Its responsibilities are authentication, per-account authorization, durable storage, sync APIs, safe photo uploads/downloads, and recovery on a second device. It is **not** a source of UI state during normal offline use.

### 8.2 Server tech stack

| Concern | Selection |
|---|---|
| Language / framework | Python 3.12+ (choose a supported version) + Flask, **application factory** and versioned Blueprints |
| REST validation | Marshmallow or Pydantic (pick one; validate request and response contracts) |
| Persistence | PostgreSQL + SQLAlchemy 2.x |
| Schema migrations | Alembic / Flask-Migrate; checked-in migrations |
| Authentication | Email/password with strong password hashing (Argon2id where available), short-lived access token, rotating refresh token with revocation |
| API docs | OpenAPI document stored in repo (`docs/openapi.yaml`) |
| Photo storage | Private object storage in production; local isolated storage volume for dev only |
| Tests | pytest, Flask test client, PostgreSQL integration tests |
| Formatting/lint | Ruff; typing (mypy or pyright if adopted) |
| Deployment | Docker, Gunicorn, TLS reverse proxy, environment-based secrets, structured logs |
| Operations | Health checks, DB backups, error monitoring, retention and restore drills |

- Use Flask's built-in server **only for development**; deploy with a production WSGI server. See [Flask deployment guidance](https://flask.palletsprojects.com/en/stable/deploying/).
- No public user collection endpoint may be served without authentication and object ownership checks.
- Deployment target (VPS, PaaS, or managed service), storage provider and hostname are **configuration choices**, not assumptions about existing infrastructure.

### 8.3 Backend logical entities

`User`, `RefreshToken` (hashed/revocable), `Kit`, `BuildStage`, `BuildLogEntry`, `BuildSession`, `Expense`, `KitPhoto`, `PhotoObject`, `SyncChange`/change cursor, and a processed-operation/idempotency table.

- User-owned tables have `user_id` and owner-scoped queries/constraints.
- Client-generated UUIDs remain stable across Android and server. IDs do **not** depend on PostgreSQL auto-increment.
- Each record has server-managed version/revision, UTC timestamps, and a deletion tombstone where relevant.
- Never persist Android device-local photo file paths in the remote database. Store private object keys and metadata.

### 8.4 Minimal REST contract (versioned)

All paths below begin with `/api/v1`. Exact JSON schemas must be specified in OpenAPI **before implementing the Android remote client**.

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/health` | Liveness (no sensitive server metadata) |
| `GET` | `/ready` | Check PostgreSQL readiness and migration state |
| `POST` | `/auth/register` | Create optional cloud account |
| `POST` | `/auth/login` | Issue access and refresh tokens |
| `POST` | `/auth/refresh` | Rotate refresh token and renew access |
| `POST` | `/auth/logout` | Revoke refresh session |
| `GET` | `/auth/me` | Current authenticated account |
| `GET` | `/kits` | Paginated user-owned kits (diagnostics/recovery) |
| `POST` | `/kits` | Create user-owned kit with client UUID, idempotently |
| `GET` | `/kits/{id}` | Read user-owned kit |
| `PATCH` | `/kits/{id}` | Update kit with expected revision / ETag |
| `DELETE` | `/kits/{id}` | Soft delete, retaining tombstone for sync |
| `GET/POST` | `/kits/{id}/{kind}` | List or create stage, journal or session records |
| `GET/PATCH/DELETE` | `/kits/{id}/{kind}/{record_id}` | Read, edit or delete a build record |
| `GET/POST` | `/expenses` | List or create ledger entries |
| `GET/PATCH/DELETE` | `/expenses/{id}` | Read, edit or delete a ledger entry |
| `GET/POST` | `/kits/{id}/photos` | Validate/authenticate and upload photo |
| `GET` | `/kits/{id}/photos/{photo_id}` | Authorized photo retrieval / short-lived URL |
| `DELETE` | `/kits/{id}/photos/{photo_id}` | Delete metadata and schedule object cleanup |
| `POST` | `/sync/push` | Idempotent batch of local changes with revision checks |
| `GET` | `/sync/changes?cursor=...` | Paginated changes (including deletions) since cursor |

Additional stage, log, session and expense data may be handled via documented batch sync or resource endpoints; no hidden API contracts. Use standard errors (`400`, `401`, `403`, `404`, `409`, `413`, `422`, `429`, `500`) with a consistent `{code, message, details?, requestId}` shape and no secrets.

### 8.5 Authentication, security and privacy

- Cloud accounts are optional. Provide **Guest / Continue offline** on Android.
- Hash passwords with a modern adaptive algorithm, never plaintext or reversible encryption.
- Protect authentication endpoints with rate limiting and generic error messages; require HTTPS; securely rotate/revoke refresh credentials.
- Android uses Android Keystore-backed token protection. Never log passwords, tokens, private photo URLs, or sensitive user data.
- Authorize each object against `user_id`. A valid token alone does not authorize access to another user's UUID.
- Validate types, enumerations, money ranges, stage order, mime/file signature and maximum upload size. Strip sensitive photo metadata.
- Define CORS only if a trusted browser client is later introduced; Android native clients do not need an open CORS policy.
- Maintain account deletion/data export workflows and a privacy policy before public cloud release.
- Use HTTPS, secret management, least-privilege DB credentials, DB backup encryption and recovery testing.

---

## 9. Offline-to-Cloud Sync Design

This is a **nontrivial feature**, with its own planned milestone and tests. Do not assume Retrofit calls alone provide synchronization.

### 9.1 Core rules

1. **Room remains the Android source of truth.** All user actions mutate local records first.
2. On write, atomically save the domain change and a persistent outbox item in the same Room transaction (when signed in).
3. Use WorkManager with connectivity constraint, retry and exponential backoff; expose sync status without blocking normal use. [Android offline-first guidance](https://developer.android.com/topic/architecture/data-layer/offline-first).
4. The server deduplicates client operations by operation UUID and returns authoritative record revisions.
5. Pull changes using server-generated cursors (do not rely solely on device wall-clock timestamps). Apply batch updates to Room transactionally.
6. Delete propagation uses tombstones rather than immediate hard deletion. Server garbage-collects tombstones only after a documented safe retention window.
7. **Conflicts:** send expected revision; server returns `409` on a stale version. Preserve local unsynced data and surface a conflict resolution choice (e.g., **Keep local** / **Use cloud**), never silently discard a build or photo.
8. **First sign-in:** explain what will upload; explicitly ask whether to merge local data with the account or keep collections separate. Never silently replace one with the other.
9. **Sign out:** revoke remote session and stop sync; ask whether to retain the device's local collection. Logging out must not erase offline data by surprise.
10. **Photos:** metadata and media are distinct sync steps; retry uploads/downloads safely with size limits and checksums. Do not mark a photo synced before its content is durable.

### 9.2 Sync edge cases to test

- Create/edit/delete while offline, reconnect and upload exactly once.
- App killed between local commit and upload; retry succeeds without duplicates.
- Two devices edit the same kit; stale revision produces visible conflict resolution.
- Deleted kit and late changes from second device; no unwanted resurrection.
- Partial media upload, timeout, quota/error, and safe retry.
- Existing local collection attached to a new/old account without silent data loss.
- Clock skew; empty changes; expired cursor/token; server outage.

---

## 10. Roadmap and Checklists

See [Implementation progress](IMPLEMENTATION_PROGRESS.md) for completed work, commit history, and recorded verification.

Estimates are **rough solo-developer planning effort**, not promises. Implement in small verifiable increments; update dates only after measuring actual progress.

### Milestone A — Local MVP (approximately 9–12 part-time weeks)

#### Phase 0 — Repository and UI foundation
- [x] Confirm the Nubmark project name, application ID `id.my.chromazone.nubmark`, and minimum Android API 26.
- [x] Confirm the Android Gradle layout, Compose, the version catalog, and Room with KSP.
- [x] Configure Hilt for the local database, repository, and feature ViewModels.
- [x] Configure DataStore for the persisted timer state.
- [x] Apply the Figma light palette, typography, and corner radii to the Compose Material 3 theme.
- [x] Add reusable cards, status badges, progress indicators, and accessible labels.
- [x] Implement five typed destinations and the Figma Material 3 navigation bar with honest starter states.
- [x] Connect feature routes to real empty, loaded, loading, and error states.
- [~] Set up Gradle lint, JVM tests, formatting, and CI. GitHub Actions runs lint, JVM tests, both builds, and the Android 15 emulator tests. Formatting automation is not configured.
- [x] Establish the UUID-based Room v1 schema and export it under `app/schemas/`. Add migration tests when the schema changes.

**Exit:** App builds; five destinations navigate; theme and CI work; no backend required.

#### Phase 1 — Collection + Wishlist
- [x] Add kit and expense entities, DAOs, and Room persistence tests.
- [x] Add Room-backed collection reads and spend totals, create-kit and wishlist purchase use cases, and transaction tests.
- [x] Add edit/remove use cases and update the existing purchase expense when editing its price.
- [x] Add the Add Kit and Add to Wishlist forms with Room saves and manual grade, scale, and series.
- [x] Add edit and delete kit flows, with confirmation and retained spend history on kit removal.
- [x] Show the Room-backed Collection grid with a kit image placeholder, combined search, status and grade filters, and grade sorting.
- [x] Show the Room-backed Wishlist list with search and target-price sorting.
- [x] Wire the Wishlist purchase → Backlog UI to the existing transaction, with optional price, date, and store.
- [x] Home summary with Room-backed owned totals, status counts, and up to three recently updated owned kits.
- [x] Owned kit status transitions and confirmations are available from Kit Detail. Pausing a build also pauses its timer, and completing it saves its session.

**Exit:** Collection and wishlist work fully offline with accurate owned totals.

#### Phase 2 — Kit Detail, checklist and journal
- [x] Kit Detail Overview / Build Log / Photos / Notes UI.
- [x] Stage model and default template; done/skip/edit/reorder; progress calculation tests.
- [x] Add, edit, and remove dated build log entries, with notes and optional photo attachments.
- [x] Build list with Room-backed active kits and progress rings. Cards open the editable checklist. Home and Collection show the same saved progress.
- [x] Gallery import, compression, thumbnails, cover photo and recoverable cleanup.

**Exit:** A real kit can be built and documented end-to-end using the approved UI.

#### Phase 3 — Build timer and sessions
- [x] Persist a single timer in DataStore and measure active time using the monotonic clock. Test duration and clock recovery with a fake clock.
- [x] Start, pause, resume, and stop the timer. Save completed sessions in Room and recover interrupted saves by session UUID.
- [x] Add timer controls to Kit Detail, a mini player above the five tabs, and completed sessions in Build Log. Notifications are optional and deferred.
- [x] Verify force-stop and relaunch on Android. Test clock changes and reboot recovery with injected clocks.

**Exit:** Sessions and accumulated time are correct; reboot anomalies can be reviewed and corrected.

#### Phase 4 — Costs, statistics and local recovery
- [x] Per-kit and overall expense ledger. Kit purchase prices use the existing purchase record, and users can add, edit, or delete separately recorded paint, tool, and other expenses.
- [x] Home and Profile statistics show owned-kit status and grade counts, spending, and recorded time from completed sessions. Home includes shortcuts to Collection, Wishlist, Builds, and Statistics.
- [x] ZIP export and replacement restore with checksums, reference validation, staged photos, and interrupted-restore recovery.
- [~] Consistent currency formatting, accessibility, empty/loading/error states.
  - [x] Every amount uses `Rp` and the digit grouping of the app language.
  - [x] Home, Collection, Wishlist, Builds, Kit Detail, forms, Expenses, and Statistics have labeled loading states and errors with a retry. Lists also have empty states.
  - [~] An emulator test checks that every tappable item on the main screens has screen reader text in both languages. Its first CI run is pending.
  - [ ] TalkBack check on a phone.
  - [x] Collection and Wishlist show the no-results message below the filters while the keyboard is open.

**Exit:** Expense totals reconcile and full local data/photos can be restored.

#### Phase 5 — Android local release hardening
- [x] Instrumented Room and migration tests, Compose flow tests, and a 522-kit Collection check on Android 15. The Galaxy A35 Collection timing and scroll measurements are recorded in [the implementation log](IMPLEMENTATION_PROGRESS.md#december-8-galaxy-a35-local-qa).
- [x] App icon, splash, language resources, privacy copy, and an empty first launch. Verified on the optimized Android 15 release variant.
- [x] Keep all five tab labels readable on narrow screens at 200% font. Verified the optimized Android 15 build in English and Indonesian.
- [x] Recheck Kit Detail on the Galaxy A35. Overview and Ringkasan stayed on one line at 130% and 200%. Notes and Catatan were reachable with a horizontal swipe.
- [x] Audit Android permissions and signing for the optimized local APK. Offline Android 15 smoke testing passed with a disposable signature.
- [x] Verify the optimized build at the Android API 26 minimum. A clean AOSP emulator opened Home and the offline Profile using a QA-only signature.
- [~] Internal/closed Android testing. The signed release workflow, privacy policy, and store text are ready in [RELEASE.md](RELEASE.md). The upload key, Play Console setup, and testers are pending.

TalkBack and Android's built-in device transfer are deferred to follow-up QA. TalkBack should pass before the first public release. The visual large-text check and Collection timings cover the scenarios above.

**Exit:** Milestone A definition of done is met without a server.

### Milestone B — Flask Cloud Beta (approximately 6–9 additional part-time weeks)

#### Phase 6 — Flask backend foundation
- [x] Create `backend/` Python project with app factory, Blueprints, env-based config, Ruff and pytest.
- [x] Set up PostgreSQL, SQLAlchemy and Alembic through Flask-Migrate. The initial account schema passed upgrade, downgrade and re-upgrade on disposable PostgreSQL 17.
- [x] Set up Docker dev environment, DB health check and production WSGI entrypoint. Hosted CI built and started the image without a network, and verified that it contains the migrations.
- [x] Define OpenAPI schemas, canonical UUIDs, ownership, revisioning and error format. Liveness and its error contract are documented. The six draft record shapes and deletion tombstone now have service-free contract tests. Draft authentication operation contracts are now covered. Collection and sync operation contracts remain pending.
- [x] Add API CI using an ephemeral PostgreSQL test DB. Both the socket-only local harness and hosted API workflow passed.

**Exit:** Backend boots reproducibly; `/api/v1/health` and migration/test checks pass.

Foundation initialized by explicit request ahead of the Android milestones:
`backend/` provides `/api/v1/health`, JSON HTTP errors, request IDs, a WSGI entrypoint,
and tests. `/api/v1/health` reports process liveness and
`/api/v1/ready` checks PostgreSQL connectivity and migration state.
`docs/openapi.yaml` also describes shared Cloud Beta record shapes for future
operations. A contract test rejects malformed UUIDs, invalid revisions, fractional
IDR, and private photo fields. Authenticated operations must validate ownership
and relationship rules in the service and database.
The database foundation has a PostgreSQL account migration and hosted CI.
OpenAPI describes the implemented authentication paths. Kit operations have request and response contracts. Stage, journal and session operation contracts also match the live routes. Expense operations are documented. Photo operations are documented. The pull change feed has a cursor and page contract. The draft push contract defines bounded batches, operation UUIDs, create and conditional mutation payloads, and replay acknowledgments. The push route applies non-media operations atomically and returns stored revisions for exact retries. Android remains local-only.
Verification: Python 3.12, 8 pytest tests passed; Ruff lint/format checks passed;
Flask CLI route discovery and the WSGI health smoke check passed.

Docker runtime is configured through `backend/Dockerfile` and root `compose.yaml`,
using Gunicorn, a non-root user, locked production dependencies, and an HTTP
health check. With a configured database URL, the health check uses database readiness.
Verification: Compose config and image build passed; the container became healthy,
host HTTP health returned 200, and the runtime user was confirmed non-root with
pytest/Ruff absent. The existing 8 backend tests and Ruff checks also passed.

#### Phase 7 — Auth and cloud data APIs
- [~] Implement register/login/refresh/logout/me and secure password/token handling. The five routes work using Argon2id and revocable hashed credentials. Concurrent refresh consumes a credential once. Reuse revokes that session and preserves separate sessions. Expired credential cleanup, deployment controls and public account recovery remain open.
- [x] Add owner-scoped CRUD/storage for Kit, BuildStage, BuildLogEntry, BuildSession and Expense. Kit endpoints now enforce account-scoped UUIDs, bounded UUID pagination, repeatable creates, conditional revisions and deletion tombstones. PostgreSQL also scopes build stages, journal entries and sessions to their parent kit. Deleting a kit tombstones its build records in the same transaction. The child API now supports paginated reads and revisioned writes for stages, journal entries and completed sessions. Expense entries support bounded reads and revisioned writes. Deleting a kit unlinks its expenses and retains them in the ledger.
- [x] Implement photo upload/retrieve/delete with validation and private development storage. The local Linux adapter bounds uploads, checks file contents, normalizes JPEG and PNG, and writes a private full-size image and thumbnail. The authenticated API lists, uploads, retrieves and deletes photo metadata and files. It validates journal attachments within the same kit. A kit can select one of its active photos and clears the cover on deletion. The development reconciliation command removes tombstoned and unreferenced file pairs while preserving live objects. Production storage remains in Phase 9.
- [x] Add consistent validation, pagination, idempotency, rate limiting, structured errors. Authentication validates request bodies, uses structured errors, and shares a request limit per source address across workers. Edge limits and trusted proxy configuration belong to deployment.
- [x] Write tests for unauthorized access, cross-account isolation, duplicates and limits.

**Exit:** Authenticated API can safely persist an account's full collection without cross-user leaks.

#### Phase 8 — Android/cloud integration
- [x] Add Retrofit client and typed API DTOs **without exposing them to Compose UI**. JVM tests use loopback HTTP fixtures to verify auth, updates, paged changes, and private photo transfers.
- [x] Add optional sign-in/profile sync settings and clear local-to-cloud consent flow. A configured debug build shows Cloud Sync in Profile. Registration and sign-in can run against a disposable loopback backend. Consent is bound to the account and kept in the encrypted session outside backups. The release build keeps Cloud Sync unavailable pending the beta rollout gate.
- [x] Implement durable outbox and WorkManager push/pull with server cursors. The backend now emits committed per-account revisions and tombstones through the pull endpoint. The push API handles conditional batches and replay acknowledgments. Room v6 preserves existing records and queues local changes in the same transaction once capture is enabled for an account. Guest writes stay local. Room v7 keeps immutable push payloads and account cursors, with conditional acknowledgment and transactional cursor updates. Non-media record conversion preserves UUIDs, UTC dates, measured durations and whole IDR. Room v8 applies non-media pull records without echoing them, preserves conflicting local changes, and keeps photo references pending until their files arrive. The bounded Android cycle retries frozen pushes before reading new changes, and retains rejected leases for review. A configured debug build schedules one immediate and periodic WorkManager cycle after explicit consent. The worker requires connectivity and the matching account, and stops scheduling on pause or sign-out. A focused Android 15 fixture ran the real WorkManager worker before and after consent. It verified cloud publication after consent and kept the local kit through sign-out. The release variant keeps this scheduler disabled.
- [x] Implement conflict UI, tombstones, signed-in/signed-out transitions. Profile offers explicit choices for conflicting edits and deletions while sync is enabled. Room checks the reviewed revision and generation before replacing an edit. Keeping a kit deleted in the cloud preserves its local descendants and holds their uploads. Android 15 verified conflict choices and the Room migration. Android 15 also verified that accepting a remote photo deletion queues file cleanup. For a shared photo UUID, Keep on device preserves the local bytes and cover. Use cloud waits for a verified JPEG and thumbnail before replacing them. The file journal restores the previous pair if publication is interrupted before Room saves its receipt. Android 15 verified both choices, retry, recovery, and the 10 → 11 migration.
- [x] Implement resumable/retryable photo sync and sync status indications. The configured Android worker can fetch a full JPEG and its thumbnail with bounded streaming and SHA-256 verification. Room links the journal and cover only after verified files are available. Android also queues upload and delete attempts durably, and publishes each cover after its photo has a server revision. Android 15 verified replay after lost upload and deletion replies, cover publication, and Profile photo queue counts. A separate test used the actual Profile screen to sign in, grant consent, select Use cloud, and verify both files after scheduled sync. Each retry restarts the current bounded transfer.
- [~] Test with two devices, offline edits, token expiry and backend outage. Two independent JVM clients used a disposable Flask and PostgreSQL instance to prove shared state, deletion, refresh and separate sessions. Two independent Android Room clients on an Android 15 emulator also exchanged a photo, its cover and deletion. A separate Android 15 fixture verified that an offline edit remains queued through a refused connection, HTTP 503, and server-side access-token expiry. The real worker refreshed its session, replayed the frozen edit, and a second authenticated Room client read revision 2. QA on separate supported devices remains pending.

**Exit:** Second-device restoration works; offline edits later sync without silent data loss.

The December 8 QA run verified a kit and cover across a Galaxy A35 and a fresh Android API 37 emulator using the same disposable backend. Verification on an independent second physical phone remains required before Cloud Beta readiness or rollout. See [the implementation log](IMPLEMENTATION_PROGRESS.md) for the evidence and scope.

#### Phase 9 — Cloud deployment and beta QA
- [ ] Configure deployment target, domain, TLS, Gunicorn/reverse proxy, environment secrets.
- [ ] Run migrations, private photo storage, automated PostgreSQL/storage backups.
- [ ] Add monitoring, quotas, audit-safe logging, restore drill and incident plan.
- [ ] Review privacy policy, account/data deletion, rate limits and cost ceilings.
- [ ] Run end-to-end Cloud Beta regression tests and monitored small beta rollout.

**Exit:** Production-like environment recovers from failures and enforces authentication/ownership.

### Explicitly deferred features

- [ ] Advanced charting.
- [~] Shareable build cards: a completed kit can be shared as an image through the Android share sheet, without internet access. Its first CI run is pending.
- [ ] Barcode scan and licensed catalog enrichment.
- [ ] Paint/tool inventory and supply consumption.
- [ ] Widgets, dark theme, community features.

---

## 11. Testing and Release Gates

| Layer | Required verification |
|---|---|
| Domain | Status transitions, skipped-stage progress, ledger arithmetic, owned vs wishlist counts |
| Timer | Fake-clock start/pause/resume/stop, app-process recovery, clock anomalies |
| Android persistence | DAO foreign keys, cascades/SET NULL, migrations, UUIDs, outbox atomicity |
| Media/backup | Photo compression and deletion, ZIP tampering/path traversal, failed restore rollback |
| Compose UI | Add-kit, wishlist purchase, stage completion, timer and empty-state flows |
| Flask API | pytest unit/integration, schema validation, migrations, ownership, unauthorized requests |
| Auth/security | Wrong credentials, rate limits, refresh rotation, revoked tokens, upload limits, IDOR tests |
| Synchronization | Lost connection, duplicated request, edit conflicts, tombstones, two devices, first upload |
| CI | Android lint/test/assemble; backend Ruff/pytest/migration smoke tests |
| Deployment | HTTPS, no development server/debug, backup restoration, log/secret scan |

### Definition of Done — Local MVP

- [ ] P0 features work on supported Android versions without requiring internet/login.
- [x] The approved `DESIGN.md` navigation and clean light visual language are implemented.
- [x] Counts, progress, build times and spending reconcile with persisted data in Android 15 fixtures.
- [x] Photos and JSON records survive an export/restore; malformed input fails safely. Verified through the local document picker on a fresh Android 15 install with system backup disabled.
- [x] App relaunch and process death preserve an active session. Injected clock and boot tests verify review after an uncertain interval.
- [x] Required Android JVM tests, lint and builds pass in GitHub Actions. The standard Linux runner passed both variants and test APK assembly. The same workflow runs the Android 15 emulator suite. Re-run the short phone check in [RELEASE.md](RELEASE.md), because the design changed after the Galaxy A35 run.

### Definition of Done — Cloud Beta

- [ ] Optional cloud account can be created, signed in, refreshed and revoked securely.
- [ ] Flask/PostgreSQL APIs store all synchronizable records and private photos per user.
- [ ] Android app remains usable offline; queued changes sync later, with conflict protection.
- [ ] Second device can restore all cloud-synced data and photos.
- [ ] Ownership, idempotency, tombstones, auth, migration, upload and recovery tests pass.
- [ ] HTTPS deployment and tested backups are in place; core features remain guest-accessible.

---

## 12. Risks, Mitigations and Open Decisions

| Risk | Mitigation |
|---|---|
| Backend introduces unnecessary work for single-device use | Separate milestones; local-first works before and after Cloud Beta. |
| Sync conflicts or accidental data loss | Stable UUIDs, versions, tombstones, outbox, first-upload consent, conflict UI and tests. |
| Price counted twice | Canonical `Expense` ledger, not `Kit.pricePaid` + expense. |
| Stage progress mismatches UI | Store stage states; derive percentage from applicable stages. |
| Timer drift/reboot uncertainty | Monotonic timing within boot; recover for review, fake clock tests. |
| Photos/storage become expensive | Compression, storage limits, quotas, cleanup, optional cloud uploads. |
| Backup file/DB partial failure | Staging, checksums, recovery journal, transactional DB changes, tests. |
| Public API leaks account data | Central auth and per-object owner verification, integration tests. |
| Evolving schemas break clients | Versioned `/api/v1`, Alembic/Room migrations, contract tests. |
| Scope creep | Freeze P0/P1, track P2 ideas separately. |

**Open decisions (do not block Android local MVP):**
- [ ] Flask production hosting provider, hostname and photo object store.
- [ ] Email verification/recovery solution and sending provider for Cloud Beta.
- [ ] Cloud limits and retention policy (storage per account, backups, deleted records).
- [ ] Exact conflict-resolution UI copy, based on user testing.
- [ ] Whether dark theme and CSV export enter P2 or a later release.

**Next actionable steps:** follow [RELEASE.md](RELEASE.md) to sign the Local MVP, check it on a phone with TalkBack, and start internal testing. Cloud Beta waits until the Local MVP has testers.
