---
name: nubmark-android-compose
description: Implement and review Nubmark Android screens, Compose navigation and state, and Room-backed features. Use for Kotlin, Material 3, ViewModels, accessibility, or persistence work in Nubmark.
---

# Nubmark Android and Compose

Start at the repository root. Read AGENTS.md and docs/PLAN.md. Read docs/DESIGN.md before changing UI. Inspect the existing feature, app module and Gradle version catalog before choosing APIs or adding dependencies.

## Implement a feature

- Separate the route, which collects state with lifecycle awareness and handles one-off effects, from a stateless screen that takes immutable state and event callbacks. Send typed UI events to the ViewModel. Keep costly work and domain decisions outside composables.
- Use the project Material 3 theme, string resources, stable item keys, and previews with representative states. Verify safe-area insets, font scaling, meaningful semantics, and useful empty or error states. Preserve the five approved tabs and use type-safe Navigation Compose routes when adding navigation.
- Put persistence behind a repository. Keep Room as the Android source of truth and expose changes through Flow. Use DataStore for settings or active timer state. Check the plan before editing domain data, especially kit transitions, owned totals, purchase expenses, timer recovery, and photo paths.
- For schema changes, inspect the committed schema history. Export the new Room schema and verify the migration preserves existing user records. Stay within the active milestone when introducing storage, networking, or build dependencies.

## Verify the change

Run the relevant Gradle checks from the Android Gradle root. On Windows use gradlew.bat. Add tests for changed domain invariants or behavior. For UI changes, exercise the real navigation and important states with Compose tests or on a device or emulator when available. Report which checks ran and what could not be verified.
