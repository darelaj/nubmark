# Nubmark implementation progress

Snapshot updated on **2026-12-05**.
Android has reached **Milestone A, Phase 4**. The optional Flask backend has a separate Phase 6 foundation.
See [PLAN.md](PLAN.md) for scope and release criteria and [DESIGN.md](DESIGN.md) for the UI contract.

## What works today

| Area | Implemented behavior | Open work |
| --- | --- | --- |
| Android shell | The app launches with the blue cube mark into the light Material 3 theme. It navigates between Home, Collection, Wishlist, Builds, and Profile using typed routes, bundled Figma icons, and English and Indonesian resources. Profile opens About with the installed version and explains local storage and backups. | CI and supported-device release QA. |
| Home | Room supplies the owned total, Backlog, Building, and Completed counts and the three most recently updated owned kits. Status tiles open filtered Collection views, the empty state opens Add Kit, and recent kits show a cover when available and open Kit Detail. Active kits show saved checklist progress. Home also shows recorded build time and total spending and links to all four collection and statistics shortcuts. | |
| Kit forms | Add and edit forms save to Room. Editing loads the current details and purchase data where available. Removing a kit requires confirmation and keeps its linked expenses in spending history. | Additional Figma fields such as Wishlist priority and store link. |
| Collection | The grid shows owned kits with cover thumbnails, status badges, checklist progress for active builds, combined search, status and grade filters, and sorting by recent update, name, or grade. A card opens Kit Detail. | |
| Kit Detail | The detail screen shows the kit's saved metadata and status with Overview, Build Log, Photos, and Notes tabs. Edits update the same screen through Room, and deleting a kit returns to its originating list or Home. Users can start, pause, complete, and reopen owned builds, see completed sessions in Build Log, and open kit expenses from Notes. | |
| Build checklist | A new build gets seven default stages in Room. Users can mark them done or skipped, rename, reorder, or remove them. Progress follows applicable stages, and pausing or reopening keeps the checklist. | |
| Builds | Room supplies active builds in order of last update. Each card shows saved checklist progress, a start date when available, and a shortcut to Kit Detail. When the list is empty, users can open Collection. | |
| Timer and sessions | DataStore keeps one running or paused timer. The app measures elapsed time within the same boot and offers duration review after a restart or clock change. Kit Detail and the mini player show the timer, and stopping it or completing its kit saves a Room session. | Optional notifications. |
| Build journal | Users can add, edit, and delete dated entries with an optional title or attached kit photos. Room stores the entries per owned kit, newest date first. | |
| Kit photos | The system picker imports owned-kit images into private storage, normalizes orientation, strips EXIF metadata, and saves a copy up to 1600 px and a thumbnail up to 400 px. Users can select a cover, view photos full-screen, and remove them. Room links journal attachments, and orphaned files are cleaned after kit deletion and on launch. | Photo backup and restore. |
| Wishlist | The list shows wanted kits and target prices. Users can search, sort by target price, edit, delete, or move a kit to Backlog. The move form allows an optional actual price, date, and store. | Priority, store links, and photos. |
| Room and expenses | Room v5 stores kits, build stages, journal entries, photo metadata, completed build sessions, and expenses. Profile and Kit Detail expose overall and scoped ledgers with integer IDR amounts, categories, dates, stores, and notes. The same purchase record supplies the kit price and ledger totals. Users can log general or kit-linked costs, and deleting a kit retains its expense history. | |
| Statistics | Profile and Home open the same statistics screen. Its status and grade counts come from owned kits. Spending includes general and kit-linked expenses, and build time includes completed sessions. | Advanced charts. |
| Local backup | Profile exports and restores local ZIPs through Android's document picker. Restore validates the records and images before confirmation, applies Room changes transactionally, and recovers staged photo files after interruption. Android cloud backup excludes app data, and Android device transfer keeps the database and photos together. | Supported-device release testing. |
| Flask foundation | The application factory registers `GET /api/v1/health`. JSON errors carry request IDs. The local container runs Gunicorn as a non-root user, with locked dependencies and an HTTP liveness check. | PostgreSQL, migrations, database readiness, accounts, resource APIs, photo storage, and sync. Android works independently of this service. |

The current Android tab order follows the repository requirement to place Wishlist before Builds.
New owned kits start as Backlog, and the forms expose fields supported by the Local MVP model.

## Implementation history

| Date (WIB) | Commit | Completed task |
| --- | --- | --- |
| 2026-11-16 | `0f0c159` | Set up the single-module Android Studio project with Gradle, Compose, and starter tests. |
| 2026-11-16 | `710c17c` | Checked in the product plan, light UI specification, Android Studio project settings, and the branch and commit workflow. |
| 2026-11-16 | `c11e83c` | Added the initial product README. |
| 2026-11-16 | `999e265` | Revised the README around the app's purpose and the kit lifecycle. |
| 2026-11-17 | `bd6b910` | Added Flask configuration, versioned health endpoint, JSON errors and request IDs, WSGI entrypoint, OpenAPI health contract, and backend tests. |
| 2026-11-17 | `a591dde` | Added the Docker image and local Compose service with Gunicorn, a loopback port, and a container health check. |
| 2026-11-17 | `8bbfe61`, `2428d15` | Merged Flask and Docker into `main` through PRs #1 and #2. |
| 2026-12-02 | `8248609` | Added repository skills shared by Codex and Claude Code for Android, Compose, and engineering workflow. |
| 2026-12-02 | `37329db` | Aligned the app's minimum SDK with API 26 in the Local MVP plan. |
| 2026-12-02 | `ca126d3` | Applied the Figma light palette, typography, and shape scale to Material 3. |
| 2026-12-02 | `ef8f861` | Replaced the starter greeting with five typed destinations, translated navigation labels, and the original Figma navigation icons. |
| 2026-12-02 | `1685891` | Configured Room and KSP, added the kit and expense tables and DAOs, and committed the generated v1 schema. |
| 2026-12-02 | `30d7ced` | Added collection reads, totals, kit creation rules, and transactional Wishlist purchase handling. Tested that concurrent attempts record a single purchase and a failed expense insert leaves the status unchanged. |
| 2026-12-03 | `98e5f3c` | Added Hilt wiring and the Add Kit and Add to Wishlist forms, with validation and offline saves. |
| 2026-12-03 | `942f9bc` | Connected Collection and Wishlist screens to Room. Added search, filters and sorting, placeholders, and list states. |
| 2026-12-03 | `bc641ca` | Merged the Android and shared-skill work through PR #3, preserving the individual task commits. Resolved the branch-naming wording in `AGENTS.md` and deleted the merged feature branches. |
| 2026-12-05 | `feat(android): add kit editing and removal` | Connected both lists to an edit form and added confirmed removal. Kept existing purchase identities on edits and retained spending history when deleting kits. |
| 2026-12-05 | `feat(android): move wishlist kits to the collection` | Added the Wishlist purchase form and connected it to the transactional move to Backlog. Users can move a kit without creating an expense or record the actual purchase details. |
| 2026-12-05 | `feat(android): show the owned collection on Home` | Replaced the Home placeholder with Room-backed totals, status filters, recent owned kits, and a first-kit action. Added launcher tests for a Wishlist-only collection and a mixed-status collection. |
| 2026-12-05 | `feat(android): add a Room-backed kit detail overview` | Linked Home and Collection cards to an owned kit's overview and kept the existing edit and remove flow available from the overview. |
| 2026-12-05 | `feat(android): persist build stages and status changes` | Added the Room v2 migration, an editable stage checklist, calculated progress, and contextual status actions in Kit Detail. |
| 2026-12-05 | `feat(android): add a dated build journal` | Added Build Log and Notes tabs to Kit Detail and a Room v3 migration for per-kit journal entries. |
| 2026-12-05 | `feat(android): add a local kit photo gallery` | Added Photo Picker import, private normalized images and thumbnails, covers, journal attachments, and a Room v4 migration. |
| 2026-12-05 | `feat(android): show active builds and saved stage progress` | Connected the Builds tab to active Room kits and showed consistent checklist progress in Builds, Home, and Collection. |
| 2026-12-05 | `feat(android): persist the build timer and sessions` | Added the DataStore timer, Room v5 session history, duration review, and the mini player and Kit Detail controls. |
| 2026-12-05 | `feat(android): add kit and overall expense ledgers` | Added both expense ledgers, manual expense recording and editing, and exact IDR totals based on the existing Room records. |
| 2026-12-05 | `feat(android): show collection statistics and quick access` | Added Home and Profile statistics using owned kits, recorded expenses, and completed sessions. |
| 2026-12-05 | `feat(android): add local ZIP backup and restore` | Added local document export, validated replace-all restore, staged media recovery, and Android platform backup rules. |
| 2026-12-05 | `feat(android): filter Collection by grade` | Added a localized grade filter that works with search and status, and a launcher-hosted test with 522 owned kits. |
| 2026-12-05 | `feat(android): add Nubmark app identity and privacy information` | Replaced the starter launcher artwork, configured the system splash and app languages, and added the localized About screen with the installed version and storage policy. |

## Recorded verification

| Checkpoint | Checks that passed |
| --- | --- |
| Flask foundation, `bd6b910` | 8 pytest tests, Ruff lint and format, Flask route discovery, WSGI health smoke check, and Python package build. |
| Docker, `a591dde` | Compose configuration and image build. The container reported healthy, the host health request returned HTTP 200, and the running process was verified to use a non-root user with development dependencies absent. |
| Android UI, `ef8f861` | Debug build, JVM tests, lint, and 2 Android 17 emulator tests. Checked navigation visually at normal and 200% font scale. |
| Room, `1685891` | Debug build, JVM tests, lint, and 4 emulator tests. Inspected the generated v1 schema. |
| Collection rules, `30d7ced` | Debug build, JVM tests, lint, and 9 emulator tests covering storage and purchase behavior. |
| Forms, `98e5f3c` | Debug build, JVM tests, lint, and 11 emulator tests, including form validation and a Room save with purchase cost. Checked Add Kit visually in the emulator. |
| Lists and combined `main`, `942f9bc` and `bc641ca` | Debug build, JVM tests, lint, and 13 emulator tests, including search with status filtering and Wishlist price order. Checked both empty lists visually on the feature branch. The combined branch also passed 8 backend tests, Ruff lint and format, and Compose configuration validation. |
| Edit, remove, and move kits | `assembleDebug`, `testDebugUnitTest` (1 test), `lintDebug` (0 errors, 29 warnings), and `assembleDebugAndroidTest` passed. Kotlin domain and SQLite v1 smoke checks passed, along with the patch and localized string checks. ADB found no attached device or emulator, so the instrumented Room and Compose tests were compiled and await a device run. |
| Room-backed Home | `assembleDebug`, `testDebugUnitTest` (4 tests, including 3 Home summary tests), `lintDebug` (0 errors, 30 warnings), and `assembleDebugAndroidTest` passed. The English and Indonesian resource names match. The cloud Android 15 software emulator connected over ADB but did not finish booting. APK installation failed in the emulator's Package Manager before app launch, so device execution remains pending. |
| Kit Detail overview | `assembleDebug`, `testDebugUnitTest` (4 tests), `lintDebug` (0 errors, 30 warnings), and `assembleDebugAndroidTest` passed. The launcher test covers both entry points, refreshing after an edit, and returning to Collection after removal. A Room test covers observation across purchase, edit, and removal. Device execution is pending while the cloud emulator boots. |
| Build checklist | `assembleDebug`, `testDebugUnitTest` (7 tests), `lintDebug` (0 errors, 32 warnings), and `assembleDebugAndroidTest` passed. Five focused tests passed on the Android 15 software emulator, covering the Room 1 → 2 migration, stage and status transactions, and starting a build from Home with persisted progress after reopening its detail screen. The generated migration SQL also passed a host SQLite smoke check. The full connected suite was stopped after its first Compose test stalled. |
| Build journal | `assembleDebug`, `testDebugUnitTest` (7 tests), `lintDebug` (0 errors, 32 warnings), and `assembleDebugAndroidTest` passed. The Android 15 emulator passed both Room migrations, both journal repository tests, journal creation and deletion from Kit Detail, and the checklist regression. Host SQLite also verified the generated 2 → 3 SQL preserved existing stages and cascaded journal deletion. |
| Home and Kit Detail follow-up | Two Android 15 launcher tests passed on the journal branch. They cover saving the first owned kit from a Wishlist-only dashboard, owned counts and recency, the Collection status filter, and opening, editing, and removing a kit from Kit Detail. |
| Kit photos | `assembleDebug`, `testDebugUnitTest` (7 tests), `lintDebug` (0 errors, 35 warnings), and `assembleDebugAndroidTest` passed. Eight Android 15 tests passed, covering all three migrations, EXIF rotation and location removal, thumbnail sizing, cover and attachment links, failed imports and orphan cleanup, and journal creation and removal from Kit Detail. The gallery test intercepts the picker result to check import and removal from the launcher. A separate smoke check selected a synthetic image through the actual Android Photo Picker, verified the private 880 × 620 JPEG and 400 × 282 thumbnail, and checked that the cover rendered in both Home and Collection. Host SQLite also verified the generated 3 → 4 migration SQL. |
| Active builds | `assembleDebug`, `testDebugUnitTest` (7 tests), `lintDebug` (0 errors, 35 warnings), and `assembleDebugAndroidTest` passed. Host SQLite verified that the query filters to active kits, omits skipped stages, and includes active kits with no stages. Four Android 15 Room tests and two launcher tests passed. The launcher checks covered opening Collection from an empty Builds tab, shared saved progress across Collection, Home, and Builds, returning to Builds after visiting Collection, opening the saved checklist, and the existing Home status filters and Kit Detail flow. |
| Timer and sessions | `assembleDebug`, `testDebugUnitTest` (9 tests), `lintDebug` (0 errors, 36 warnings), and `assembleDebugAndroidTest` passed. The new JVM tests verify monotonic elapsed time and conservative recovery after a reboot or clock change. Host SQLite verified the generated 4 → 5 SQL, cover preservation, and session cleanup on kit removal. Eight Android 15 tests passed, covering all migrations, one active timer, pause and relaunch timing, simulated reboot review, interrupted-save recovery, and pausing, resuming, and saving a session from Kit Detail and the mini player. A separate emulator smoke check force-stopped the app during a running session and reopened it in a new process. The timer advanced from 16 to 54 seconds while the DataStore file checksum stayed the same. |
| Expense ledgers | `assembleDebug`, `testDebugUnitTest` (9 tests), `lintDebug` (0 errors, 36 warnings), and `assembleDebugAndroidTest` passed. A host SQLite check covered the overall and per-kit queries, date order, and retained expense links after kit removal. Three focused Android 15 tests passed. They covered purchase identity, retained expenses, exact high-value totals, adding general and kit-linked expenses from the launcher, and the separate and combined totals. |
| Collection statistics | `assembleDebug`, `testDebugUnitTest` (11 tests), `lintDebug` (0 errors, 36 warnings), and `assembleDebugAndroidTest` passed. Two Android 15 launcher tests passed. The shared fixture showed identical recorded time and spending in Home and Profile, counted owned grades, and excluded Wishlist. The existing Home status filter, recency, and Kit Detail flow also passed. |
| Local ZIP backup | `assembleDebug`, `testDebugUnitTest` (15 tests), `lintDebug` (0 errors, 37 warnings), and `assembleDebugAndroidTest` passed. Four Android 15 tests verified the backup rules, a complete data and image round trip, database and photo rollback, and rejection of conflicting photo files. The APK manifest references both backup XML files. A separate Android 15 smoke test used the system document picker to export a disposable kit, journal entry, linked cover and completed 21m 35s session. After uninstalling and freshly installing the app, Home was empty. Restoring the ZIP through the picker recovered the exact cover and journal links, full-size and thumbnail SHA-256 checksums, and session duration with Android system backup disabled throughout. The device-transfer rules were checked in the APK and on Android 15. A two-device transfer was outside the test setup. |
| Collection grade filter | `assembleDebug`, `testDebugUnitTest` (15 tests), `lintDebug` (0 errors, 37 warnings), and `assembleDebugAndroidTest` passed. Four Android 15 tests passed, covering Collection, Wishlist order, and Home status and Kit Detail navigation. The large Collection test combined search, grade and status on 522 owned kits, excluded Wishlist, and cleared the filters. The software emulator took 22.6 seconds to launch and verify the first visible results and 32.3 seconds to execute the search and filter test steps, including an Android launcher dialog interruption. These figures include emulator and test overhead. Physical-device performance remains to be measured. |
| App identity and privacy | Both debug APKs built, all 15 JVM tests passed, `assembleRelease` passed, and both lint variants reported 0 errors and 38 warnings. All 249 translatable resource names match. Three Android 15 instrumentation tests covered navigation, About and backup policy on the debug build. The optimized release APK was installed on the disposable offline Android 15 emulator with a temporary signer. Its clean launch showed the cube splash and an empty Home. All five tabs and the About and Local backup entry points worked. Android app locale `id` displayed the Indonesian About copy at 200% font, with scrollable content. At that size, the existing five-tab bar truncates several labels. The optimized APK is unsigned locally. Its manifest requested only the app's signature-level receiver permission and packaged the ZIP backup and device-transfer rules. |

## Next implementation tasks

1. Make the five tab labels readable at the largest Android font scale.
2. Finish the supported-version and release regression checks.

Release hardening remains in the Local MVP. The Cloud Beta phases follow the Local MVP scope in [PLAN.md](PLAN.md).

## How to keep this log current

For each completed task, add a dated entry with its outcome and related commit or PR when available.
Update the status table if the work changes what users can do. Record the checks that ran and any
remaining investigation. Keep the entry with the task's code and roadmap update.
