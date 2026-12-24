# Nubmark implementation progress

Snapshot updated on **2026-12-25**.
Android has reached **Milestone A, Phase 5**: the Local MVP features are complete, and phone checks and Play testing remain. The optional Flask backend and debug-only Cloud Sync are in Phase 8.
See [PLAN.md](PLAN.md) for scope and release criteria and [DESIGN.md](DESIGN.md) for the UI contract.

## What works today

| Area | Implemented behavior | Open work |
| --- | --- | --- |
| Android shell | The app launches with the blue cube mark into the light Material 3 theme. It navigates between Home, Collection, Wishlist, Builds, and Profile using typed routes, bundled Figma icons, and English and Indonesian resources. Profile opens About with the installed version and explains local storage and backups, with a link to the privacy policy. | Supported-device release QA. |
| Home | Room supplies the owned total, Backlog, Building, and Completed counts and the three most recently updated owned kits. Status tiles open filtered Collection views, the empty state opens Add Kit, and recent kits show a cover when available and open Kit Detail. Active kits show saved checklist progress. Home also shows recorded build time and total spending and links to all four collection and statistics shortcuts. | |
| Kit forms | Add and edit forms save to Room. Editing loads the current details and purchase data where available. Removing a kit requires confirmation and keeps its linked expenses in spending history. | Additional Figma fields such as Wishlist priority and store link. |
| Collection | The grid shows owned kits with cover thumbnails, status badges, checklist progress for active builds, combined search, status and grade filters, and sorting by recent update, name, or grade. A card opens Kit Detail. | |
| Kit Detail | The detail screen shows the kit's saved metadata and status with Overview, Build Log, Photos, and Notes tabs. Edits update the same screen through Room, and deleting a kit returns to its originating list or Home. Users can start, pause, complete, and reopen owned builds, see completed sessions in Build Log, and open kit expenses from Notes. | |
| Build checklist | A new build gets seven default stages in Room. Users can mark them done or skipped, rename, reorder, or remove them. Progress follows applicable stages, and pausing or reopening keeps the checklist. | |
| Builds | Room supplies active builds in order of last update. Each card shows saved checklist progress, a start date when available, and a shortcut to Kit Detail. When the list is empty, users can open Collection. | |
| Timer and sessions | DataStore keeps one running or paused timer. The app measures elapsed time within the same boot and offers duration review after a restart or clock change. Kit Detail and the mini player show the timer, and stopping it or completing its kit saves a Room session. | Optional notifications. |
| Build journal | Users can add, edit, and delete dated entries with an optional title or attached kit photos. Room stores the entries per owned kit, newest date first. | |
| Kit photos | The system picker imports owned-kit images into private storage, normalizes orientation, strips EXIF metadata, and saves a copy up to 1600 px and a thumbnail up to 400 px. Users can select a cover, view photos full-screen, and remove them. Room links journal attachments, and orphaned files are cleaned after kit deletion and on launch. | |
| Wishlist | The list shows wanted kits and target prices. Users can search, sort by target price, edit, delete, or move a kit to Backlog. The move form allows an optional actual price, date, and store. | Priority, store links, and photos. |
| Room and expenses | Room v11 stores kits, build stages, journal entries, photo metadata, completed build sessions, and expenses. Profile and Kit Detail expose overall and scoped ledgers with integer IDR amounts, categories, dates, stores, and notes. The same purchase record supplies the kit price and ledger totals. Users can log general or kit-linked costs, and deleting a kit retains its expense history. | |
| Statistics | Profile and Home open the same statistics screen. Its status and grade counts come from owned kits. Spending includes general and kit-linked expenses, and build time includes completed sessions. | Advanced charts. |
| Local backup | Profile exports and restores local ZIPs through Android's document picker. Restore validates the records and images before confirmation, applies Room changes transactionally, and recovers staged photo files after interruption. Android cloud backup excludes app data, and Android device transfer keeps the database and photos together. | Supported-device release testing. |
| Flask foundation | The application factory provides liveness, database readiness, account authentication and owner-scoped kit CRUD. JSON errors carry request IDs. The local container runs Gunicorn as a non-root user, with locked dependencies and an HTTP health check. | Expired credential cleanup, related resource APIs, photo storage, and sync. Android works independently of this service. |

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
| 2026-12-05 | `fix(android): keep navigation labels readable at large font sizes` | Arranged the five tabs in two rows within one navigation bar when the localized labels need more room. |
| 2026-12-06 | `fix(android): keep empty search results visible above the keyboard` | Made the filtered empty state compact and added keyboard-aware checks for the visible message and clear action. |
| 2026-12-06 | `ci(android): run build, JVM and lint checks on GitHub` | Restored the executable Gradle wrapper and configured the build, JVM and lint checks for Android pull requests. |
| 2026-12-06 | `docs(api): define draft sync record contracts` | Documented the six synced record types, canonical IDs, revisions, and deletion tombstones. Added contract tests that run without a database or server. |
| 2026-12-06 | `feat(backend): add PostgreSQL migrations for accounts` | Added opt-in PostgreSQL wiring and a reversible initial account migration. Flask startup and liveness remain available without a database. |
| 2026-12-06 | `feat(backend): report PostgreSQL readiness` | Added a separate readiness route that checks the configured PostgreSQL connection and migration version. The container opts into this check when a database URL is supplied. |
| 2026-12-06 | `ci(backend): test with disposable PostgreSQL` | Added a socket-only database test harness and a hosted backend workflow that also builds and checks the container. |
| 2026-12-24 | `fix(android): unify theme surfaces, buttons, and progress bars` | Replaced the default purple-tinted Material surfaces, clipped photos to their rounded corners, and added shared buttons, filter chips, and progress bars. |
| 2026-12-24 | `fix(android): polish every screen for visual consistency` | Grouped the Profile menu, made Collection photos square, clarified the main action during a build, and aligned spacing, text styles, and fields across all screens. Static checks only; the build, lint, and tests still need CI because this machine has no JDK or Android SDK. |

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
| Large-text navigation | Both debug APKs and the optimized unsigned release APK built. All 15 JVM tests passed. `lintDebug` and `lintRelease` each reported 0 errors and 38 warnings. The optimized release variant showed all five labels in one row at the default font size and in two rows at 200% in English and Indonesian on a 400dp-wide Android 15 emulator. All five selections opened their expected screens in Indonesian at 200%. Scrolling Home revealed the first-kit action. |
| Collection no-results and integrated Android candidate | Both debug APKs and the optimized unsigned release APK built. All 15 JVM tests passed. Both lint runs reported 0 errors and 38 warnings. On Android 15, 33 persistence tests, 10 launcher and Collection tests, and 9 Home workflow tests passed. They include all four Room migrations, the 522-kit fixture, and the keyboard-related failures observed on the preceding candidate. The optimized APK showed the no-results message and Clear action above the keyboard. With system backup disabled, it restored and re-exported the disposable ZIP with exact matches for the records, the cover and thumbnail bytes, and the linked journal and 21m 35s session. |
| Build workflow and minimum Android version | The executable wrapper passed the workflow's six Gradle targets locally. The debug and instrumentation APK hashes matched the tested Android 15 candidate. The optimized build reused its compiled code and resources and repackaged the APK after refreshing Git metadata. The API 26 AOSP image passed its upstream checksum check. The emulator refused to allocate its required 7,372.80 MB userdata partition with 2,093.27 MB available, so API 26 runtime testing remains pending. |
| Cloud Beta record schemas | The locked backend environment passed 34 pytest cases and both Ruff checks. The route list contains only `/api/v1/health`. Tests cover canonical UUIDs, UTC times, revisions, whole IDR, record shapes, and deletion markers without starting a server. |
| PostgreSQL foundation | The locked backend suite, Ruff and Compose configuration checks passed. A disposable PostgreSQL 17.12 instance listened only on a private Unix socket. Alembic rendered offline SQL and passed upgrade, model parity, downgrade, repeated upgrade, and duplicate and noncanonical email rejection. |
| PostgreSQL readiness | All 39 backend tests passed with disposable PostgreSQL. Verified readiness with current migrations and safe `503` responses before migrations, after downgrade, without database configuration and when the database was unreachable. Liveness stayed available. Ruff and Compose configuration checks passed. The updated image build remains pending because the cloud Docker engine ran out of storage while pulling the test image. |
| Build checks | The [Android workflow](https://github.com/darelaj/nubmark/actions/runs/47596303566) passed all six Gradle targets after correcting the platform package name to `android-37.0`. The [backend workflow](https://github.com/darelaj/nubmark/actions/runs/47597296163) passed all 39 tests with disposable PostgreSQL. It also validated Compose and built an image that served liveness without a network and contained the migration files. Ruff lint and formatting passed. |

| Cloud Beta authentication contract | Draft OpenAPI operations define registration, login, refresh, logout and account lookup. All 45 tests passed with disposable PostgreSQL. The contract cases check request and response shapes, maximum lengths and access-token requirements. API route discovery still advertises liveness and readiness only. |

| PostgreSQL authentication sessions | All 47 backend tests passed with disposable PostgreSQL, including migration parity, preservation of existing accounts during session downgrade, credential rotation, simultaneous refresh, expiry, revocation, isolation between sessions, and account deletion cascade. Ruff passed. The backend stores token digests and session expiry. Authentication HTTP routes remain pending. |

| Account authentication API | All 50 tests passed with disposable PostgreSQL. Flask HTTP tests verify registration, Argon2id hashing, duplicate rejection, matching authentication errors, bearer identity, credential rotation and logout, no-store headers, input and body size validation, source throttling and safe behavior without PostgreSQL. Ruff passed. |

| Refresh credential reuse | The backend records digests of consumed refresh credentials for the life of a session. Reuse revokes that session, including its latest access and refresh credentials. Disposable PostgreSQL tests cover simultaneous refresh, preservation of a separate session, digest cleanup, and commit of the revocation on an HTTP `401`. |

| Owner-scoped kit API | All 53 tests passed with disposable PostgreSQL. Authenticated kit routes support bounded pagination, repeatable creation, conditional updates and soft deletion. The tests verify cross-account isolation even with identical client UUIDs, one winner for concurrent writes, retained tombstones, and rejection of server-managed fields. Ruff passed. |

| Owner-scoped build record storage | All 54 pytest cases passed with disposable PostgreSQL. A composite foreign key rejects a build record referencing another account’s kit. Kit deletion creates related tombstones in the same transaction, and account deletion removes the retained rows. HTTP operations for stages, journal entries and sessions are pending. |

| Build records API | All 56 pytest cases passed with disposable PostgreSQL. Authenticated routes list and edit stages, journal entries, and completed sessions under the owning kit. Tests cover round trips, revision conflicts, parent ownership, immutable foreign keys, date ordering, repeated creates, and deletion. OpenAPI route discovery and Ruff passed. |

| Owner-scoped expense API | All 57 pytest cases passed with disposable PostgreSQL. Tests cover general and linked expenses, whole IDR up to the 64-bit limit, invalid amounts and dates, repeatable creation, owner isolation, conditional mutation, and retained expenses after kit deletion. Ruff and OpenAPI route discovery passed. |

| Private development photo storage | All 61 tests passed with disposable PostgreSQL. The photo cases verify rotation, size limits, metadata removal, MIME matching, full-size and thumbnail round trips, cleanup and directory permissions. The Linux adapter uses generated keys and a private directory. Photo HTTP routes and production object storage remain pending. |

| Private photo API | All 62 pytest cases passed with disposable PostgreSQL and a private development directory. The HTTP fixture verifies cross-account denial, invalid photo rejection, repeated upload, journal attachment and detachment, private full-size and thumbnail delivery, stale revisions and removal of both files. Ruff and OpenAPI route discovery passed. |

| Cloud kit covers | All 62 pytest cases passed with disposable PostgreSQL. A kit can select a current photo from its own gallery. The route rejects another kit’s photo and clears the cover in the same transaction that deletes it. The migration’s composite reference agrees with the model. |

| Private photo reconciliation | All 63 pytest cases passed with disposable PostgreSQL. The local CLI preview lists counts for abandoned staging files and unreferenced photo pairs. Applying it to a disposable store preserves the active JPEG, thumbnail and unrelated files while clearing tombstoned and abandoned objects. The scanner coordinates with upload transactions through a database lock. |

| Durable sync change feed | All 66 pytest cases passed with disposable PostgreSQL. The feed records committed revisions and deletion markers for each account and uses a cursor bound to that account’s stream. Tests verify migration backfill, bounded pagination, cursor isolation, rollback, and parent and child tombstones. That test also caught a partial ORM flush before deletion, which was corrected before checkpointing. Push and the Android client remain pending. |

| Sync push payload contract | All 67 pytest cases passed with disposable PostgreSQL. The draft OpenAPI shapes bound batch size, scope child records to a kit, separate creation from conditional mutations, and return operation revisions and replay outcomes. Validation tests reject owner input and server-managed fields. |

| Atomic sync push | All 68 backend tests passed with disposable PostgreSQL. A batch creates and updates kits, stages, journal entries, sessions and expenses in order. The fixture proves exact retries do not write twice, a stale second operation rolls back an earlier update and stream events, cross-account writes fail, and kit deletion retains the expense. Ruff and OpenAPI route discovery passed. |

| Android cloud transport | Five JVM tests passed against loopback HTTP fixtures. They cover the five account routes, typed sync records and tombstones, explicit nulls and replay acknowledgments, photo transfers, structured conflicts, and redirect and cleartext behavior. Production Kotlin compiled. The App still has no network permission or cloud entry point. |

| Android protected account state | Six focused JVM tests passed, alongside the five transport tests. They cover registration, login, persisted account-scoped consent, token rotation, sign-out, endpoint changes, storage failure, and AES-GCM integrity. Android Keystore integration compiles. Device-level vault and Profile flow checks remain pending. |

| Android Cloud Sync settings | The configured debug build shows bilingual sign-in and consent settings in Profile. Both debug APKs and the optimized release APK built. The integrated host run passed 27 JVM tests with 0 skips and both lint variants reported 0 errors and 38 warnings. The two new Compose tests compiled in the test APK. The Compose and Android Keystore paths still await a device run. The settings preserve guest access and separate upload consent from sign-in. |

| Two-client backend contract | The opt-in JVM test ran against a fresh disposable PostgreSQL database and a loopback Flask process. Separate HTTP clients registered and signed in, exchanged a kit and tombstone, checked exact replay, rotated one access credential and verified that revocation left the other session active. This is host runtime evidence. Android device behavior remains pending. |

| Local MVP currency and text contrast | Two JVM tests passed. Rupiah formatting retained every digit of a total above `Long.MAX_VALUE` in English and Indonesian. The neutral badge foreground on the soft background now measures 4.69:1, up from 4.23:1. The prior Android 15 suite covered Home and Profile totals and all five navigation labels at 200% text size. Physical TalkBack, API 26 runtime and a new device regression remain pending. |

| Android transactional outbox | Room v6 adds account-scoped capture and durable change intents for all six syncable tables. A JVM test passed and host SQLite executed the Kotlin-generated migration and triggers against a Room v5 fixture. It verified schema parity, guest isolation, account scoping, generation order, rollback, cascade and pull suppression. The new Room migration and DAO instrumentation tests compiled and still need a device. No worker or upload is armed by this checkpoint. |

| Android sync receipts and cursors | The Room v7 instrumentation APK compiled. Host SQLite ran the generated 6 → 7 migration, preserved queued changes, and verified frozen payloads, stale acknowledgment protection, owner isolation and cursor rollback. The Android lease and cursor tests compiled and still need a device. |

| Android sync record conversion | Four focused JVM tests passed for the five non-media record types. They verify stable IDs, UTC timestamps and expense dates, exact whole IDR, measured timer duration, and cover references held until their photos are available. |

| Android pull inbox | Five JVM mapping and wire tests passed. Host SQLite verified the generated Room 7 → 8 inbox schema and preserved the existing cursor. The instrumentation APK compiled conflict, deletion, and cover deferral cases. The inbox preserves local edits and holds attachments until their files arrive. Device execution, conflict resolution controls and media transfer remain pending. |

| Android bounded sync cycle | Three focused JVM tests passed and the instrumentation APK built. The tests cover replay before pull, new writes, consent, an outage, unauthorized credentials, and a non-advancing page. Host SQLite verified the Room 8 → 9 migration and that blocked pushes remain durable without retrying automatically. |

| Android WorkManager scheduling | Ten focused account and sync-cycle JVM tests passed and the debug instrumentation APK built. A configured debug build schedules immediate and periodic work once the user consents. Workers check the same account before accessing the API. Pause and sign-out cancel that account’s work. Runtime WorkManager behavior awaits an Android device, and photo transfers and conflict controls remain pending. |

| Android sync conflict review | Profile exposes English and Indonesian conflict choices. Room v10 preserves existing unresolved rows, rejects stale selections and protects local children when reviewing a remote kit deletion. Ten focused JVM tests passed. The debug app and test APKs built, and host SQLite validated the generated migration and held-child queries. Android 15 passed eight targeted cases on the initial conflict commit, including Room 9 → 10 and the Profile confirmation dialog. The first instrumentation process timed out during startup, and the warmed rerun completed with 0 failures and 0 ignored tests. |

| Private photo checksums | The backend sends a SHA-256 Content-Digest for each normalized JPEG and thumbnail. A focused test verified both digests against the exact bytes returned from disposable PostgreSQL and private file storage. Ruff and formatting passed for the changed Python files. |

| Paginated Android tombstones | Four focused sync-cycle JVM tests passed. The inbox retains partial pull sequences across retry so a kit deletion can protect its children even when their tombstones straddle pages. Conflict review applies only the chosen row during an active pull. |

| Android photo outbox | The worker replays frozen photo writes, waits for the photo receipt before publishing its cover, and uses the change feed to settle deletions with lost replies. Five focused JVM mapping and cycle tests passed. Host SQLite verified upload selection, owner isolation, cover ordering, retained photos and queue counts. Both configured debug APKs built. Android 15 passed the replay case with two independent Room databases against disposable Flask and PostgreSQL. It recovered lost upload and deletion replies, synchronized the cover, and removed the reader’s file after deletion. |

| Photo queue and conflict status | Profile shows account-scoped incoming and outgoing photo counts from Room while sync is enabled. Explicit cloud deletion choices are queued for file cleanup. Android 15 passed the photo deletion review and Profile queue count cases. |

| Android private photo downloads | Three focused JVM integrity tests passed for exact chunked payloads, digest mismatch and the thumbnail byte limit. The app and instrumentation APKs built. Download retries retain their Room metadata until verified files are published, and remote tombstones remove the photo and its files. One Android 15 test against disposable Flask and PostgreSQL passed on the combined photo and Builds candidate. Two authenticated clients verified byte-identical full and thumbnail files, delayed cover linking, the journal attachment, and file removal after a remote tombstone. |

| Consented debug worker | The configured Android 15 APK ran the shipping WorkManager worker against disposable Flask and PostgreSQL. It made no upload before consent, sent the queued kit after consent, and preserved the local kit through sign-out. The four targeted tests for photo replay, worker consent, photo deletion review and Profile queue all passed on code at `ab8d373`. |

| Same-UUID photo review | Android 15 verified that Keep on device preserves the original JPEG pair and cover, and Use cloud waits for both checked downloads before replacement. The local pair survived a failed thumbnail response and a simulated interruption before the Room receipt. The 10 → 11 migration and the affected local backup round trip also passed on Android. |

| Android offline recovery | The configured app and an independent persisted Room client used disposable Flask and PostgreSQL. An offline kit edit survived a refused loopback connection and a scoped 503. The real WorkManager worker refreshed after expiry and replayed the pending edit once. The second client read revision 2. All four focused Android cases passed, including photo review, migration and the affected backup path. |

| Builds navigation icon | The single open-ended wrench uses the existing selection colors and destination. AAPT2 compiled the vector and host rendering confirmed both tints at simulated 100% and 200% label size. The Android 15 navigation test passed at 100% and 200% text size on a 400 dp screen. Both runs checked selection, destination and return to the unselected state. Standalone screenshot capture was interrupted by the emulator System UI. |

| Builds progress accessibility | Active Build cards expose the existing progress range through the ring. The visible percentage remains inside the ring and its duplicate spoken text is suppressed. The focused Android 15 Compose test passed at 200% text size and verified one progress range without duplicate percentage text. |

| Android API 26 release smoke | On 2026-12-07, a clean AOSP emulator installed the optimized APK built from `0aba5db` with a disposable QA signature. MainActivity opened the empty Home, then a tap on Profile showed Local backup and About Nubmark. Cloud Sync was absent. The emulator's System UI needed one restart during boot. |

| Cloud Sync from Profile | On 2026-12-07, `CloudProfileBackendTest` passed on Android 15 with disposable Flask and PostgreSQL. The test used Profile to sign in, confirm upload consent, and review a shared photo UUID. The local JPEG and thumbnail were intact before the choice. Use cloud scheduled WorkManager, which installed both server files byte-for-byte and updated photo metadata. Sign-out retained the local photo record. The first run lost the Compose window during an emulator System UI interruption. The retry passed one test in 266.018s. |

### December 8 cross-installation Cloud Sync QA

The Windows QA run used candidate `5037368f6546620038c7b681de6ef6d3df4b37cf` and the same debug loopback APK on both installations. APK SHA-256 was `9c2feae5a0ff8735d470f059c29e84435e68174e6268be2277670e2327d434c2`. On a Galaxy A35 running Android API 37, the tester signed in from Profile, created a local kit, set a synthetic JPG as the cover, and confirmed upload. The disposable Docker Linux, Flask, and PostgreSQL backend returned HTTP 201 for the photo upload at 06:48:07 UTC and stored one `cloud_kit_photos` row.

A fresh local API 37 emulator signed in to the same synthetic account and confirmed sync. The backend returned HTTP 200 for the original and thumbnail at 06:49:46 UTC. The receiver's Collection displayed the kit name and cover, and the photo queue was empty. Server and emulator SHA-256 values matched for both files.

| File | SHA-256 |
| --- | --- |
| Full JPEG | `55f70047cfb06aed8b6d0fe60bf0528769781fd3ec5dffa8bdda7b1ac953404c` |
| Thumbnail | `ce0647cacfb561f251a3b87065561bcf39bd6299123d096921db9c75d7093b44` |

This run covered one physical phone and one emulator. An independent second physical phone remains untested and is required before Cloud Beta readiness or rollout. Cloud Sync remains disabled in release builds. Follow the [internal QA guide](INTERNAL_QA.md).

### Kit Detail tabs at large text sizes

Kit Detail uses horizontally scrollable Material tabs with single-line labels, the existing text style, and a minimum 48 dp touch target. The focused test opens Kit Detail from Collection, selects each tab, and checks the actual text layout for wrapping and clipping. The earlier emulator attempt caught clipping in the first implementation. The Galaxy A35 retest of the updated layout is recorded below.

### December 8 Galaxy A35 local QA

The Collection fixture contained 522 synthetic owned kits and one Wishlist kit. The first Collection item was visible by 2,549 ms on a cold run and by 2,533, 2,681, and 2,634 ms on three warm runs. Search isolated `Sample kit 519` by 3,213 ms. These times are upper bounds that include UI Automator polling. Five moving swipes recorded 210 frames, with 1 janky frame and frame durations of 8 ms at p50, 9 ms at p90, and 12 ms at p95.

The test opened Kit Detail from Collection on the Galaxy A35. Overview and Ringkasan each stayed on one line in the English and Indonesian runs at 130% and 200% text size. A horizontal swipe reached Notes and Catatan. The phone settings were restored afterward. This visual check used the isolated optimized QA APK from `ebc2844f181910cde24c21085cea772c8f402189`, with the same application source and a separate application ID, launcher label, and QA signature. APK SHA-256 was `af06fed172d9f9d65d9a01e2a504364be8251470d1175b7c07cb6efdc2abbdd2`.

The owner deferred TalkBack and Android's built-in device transfer to follow-up QA. Internal/closed release testing remains open.

## 2026-12-16: Consistent top app bar

Replaced the per-screen headers (64dp and 76dp, with different padding) with the shared `NubmarkTopBar`, and gave Home a brand mark and two-tone wordmark. The Profile title no longer scrolls away.

Checks: diff review only. The machine had no JDK or Android SDK, so the build, unit tests, lint, instrumented tests and visual checks (including 2.0x font scale) have not run.

Follow-up the same day: section headings use the shared `SectionTitle` (18sp SemiBold, per DESIGN.md), imports in the touched files are sorted, and the kit form uses the 16dp screen padding. Also not compiled or run.

## 2026-12-17: Home greeting

Home shows a time-based greeting above the collection summary, in English and Indonesian, using the device time zone and rechecked every minute. Added unit tests for the hour boundaries.

Checks: diff review only. Build, tests, lint and visual checks have not run.

## 2026-12-17: Home collection photo

The My Collection card on Home shows the cover of the most recently updated owned kit that has one. Wishlist kits are excluded. Added a unit test.

Checks: static review only; not built or run locally. CI runs on the pull request.

## 2026-12-17: Completion offer

When every applicable stage of an active build is done, Kit Detail shows a card below the checklist that offers to mark the kit as completed, behind the existing confirmation. Status never changes on its own. Added a unit test for the condition.

Checks: static review only; not built or run locally. CI runs on the pull request.

## 2026-12-17: Purchase date in Kit Detail

Kit Detail shows the date of the kit's purchase expense under its series. The date is read from the existing `KIT` expense, so nothing is stored twice and there is no schema change.

Checks: static review only; not built or run locally. CI runs on the pull request.

## 2026-12-17: Progress animation

Build progress bars and the Builds ring animate to a new value over 300ms (DESIGN.md section 8).

Checks: static review locally; build, unit tests and lint run in CI on the pull request. No device check yet.

## 2026-12-17: UI polish

Empty Collection and Wishlist show only the empty-state add action, the kit form has a single back button, and kit names on cards are SemiBold. Updated `AddKitTest` for the empty state; instrumented tests have not run.

Checks: static review locally; build, unit tests and lint run in CI on the pull request. No device check yet.

## 2026-12-24: UI enhancements

Home splits the collection total by status, Statistics shows each count as a share of owned kits, and Builds cards use larger photos. Kit Detail lists grade, scale, and dates in a facts card, groups the build stages in one card, and highlights a timer in use. Screens fade and slide between destinations. All values come from existing Room data.

Checks: static review only; not built, tested, or viewed on a device. This machine has no JDK or Android SDK.

## 2026-12-24: Emulator tests and debug APK in CI

Android CI runs the instrumented tests on an Android 15 emulator in a separate job and uploads the test report. The build job uploads the debug APK. Both artifacts are kept for 14 days. Tests that need a backend are skipped.

The first complete run executed 78 tests: 68 passed, 6 were skipped, and 4 failed because of the tests themselves. Two never returned from scrolling to a Kit Detail tab that rounding had placed 1px outside its row, one expected percentage text that Builds has hidden from accessibility since December 6, and one read an unlimited text width as a clipped label. A second run exposed two timing problems: a tap that missed the save button while the keyboard was opening, and a check that ran before Home had opened. The tests now handle all of these cases. A test that takes longer than 3 minutes fails with its stack trace, and the report includes logcat.

## 2026-12-25: Screenshots in CI

`ScreenshotTest` opens the main screens with sample data and saves pictures in English and Indonesian at 100% and 200% text size. Android CI uploads them as `nubmark-screenshots`. The pictures are for people to review; nothing compares them with earlier versions.

Checks: Android CI passed on the pull request, with all four screenshot tests among 82 emulator tests (76 passed, 6 skipped).

## 2026-12-25: Fixes from the first screenshots

- Filter chips grow with the text size instead of squeezing the label against their outline.
- Wishlist cards place Edit below the kit, so names keep their full width at 200% text size.
- Text buttons in cards line up with the text above them, and Stop timer stays visible on the tinted timer panel.
- Amounts use `Rp` in English too, matching the price fields.
- Indonesian text uses "Belum dirakit" and "kamu" throughout.

Checks: PR #62 CI passed on 9aeb3fe with 76 tests passed, 6 skipped (backend required) and 0 failed.
Reviewed 19 of 83 new screenshots across both languages and text sizes. Not checked on a physical device.

## 2026-12-25: Local MVP release preparation

- Release builds are signed when the upload key is supplied through environment variables. The manual `Android release build` workflow produces the signed AAB and APK from GitHub secrets.
- Android CI signs its release build with a disposable key, builds the bundle, and fails if the release APK requests internet access.
- Added a [privacy policy](PRIVACY.md) in English and Indonesian, linked from About, and a [release guide](RELEASE.md) with the store text.
- The screenshot tests fail when a tappable item on the main screens has no text for a screen reader. They now include About.
- Expense, journal, and photo cards have less empty space below their buttons, and the Builds stage count no longer splits across lines.

Checks: PR #63 CI passed on 2316b7e, including the signed release build, the internet permission check, and the emulator tests. The release workflow needs the upload key before its first run.

## 2026-12-25: Shareable build cards

- A completed kit can be shared as an image. Kit Detail shows a preview first, then the Android share sheet.
- The image is drawn on the device and saved in a cache folder that is cleared of cards older than a day. Other apps can read only the card the user shares, and no new permission is needed.
- The privacy policy lists what a shared card contains.

Checks: static review only. The new unit and emulator tests, including pictures of the preview in both languages and text sizes, still need a CI run.

## Next implementation tasks

1. Create the upload key, check the signed release on a phone with TalkBack, and start internal testing. Follow [RELEASE.md](RELEASE.md).
2. Complete the remaining Cloud Beta checks on separate supported physical devices. Phase 9 requires a separately approved deployment environment.

Release hardening remains in the Local MVP. The Cloud Beta phases follow the Local MVP scope in [PLAN.md](PLAN.md).

## How to keep this log current

For each completed task, add a dated entry with its outcome and related commit or PR when available.
Update the status table if the work changes what users can do. Record the checks that ran and any
remaining investigation. Keep the entry with the task's code and roadmap update.
