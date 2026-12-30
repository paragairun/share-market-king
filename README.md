# Share Market King

**Rule the Market. Become the King.**

Share Market King is an Android adaptation of the ToySmart Stock Exchange board game.

## Project status

Foundation setup. The approved **Game Specification Version 2.0** is the authoritative source for game rules and product behaviour. No rule changes are permitted without explicit approval.

## Technology

- Native Android
- Kotlin
- Jetpack Compose
- A single, platform-independent game rules engine shared by offline play, AI and online multiplayer
- English, Hindi and Gujarati

## Project structure

- `app/` — Android application and presentation layer
- `core/game/` — authoritative game domain and rules engine
- `docs/` — product specification and architecture notes

## Build

Open the project in the current stable Android Studio and allow Gradle sync. The Android SDK and JDK 17 are required.

## Product principles

- Preserve the approved rules exactly.
- Keep game rules out of UI code.
- Validate every action against authoritative game state.
- Persist enough state to resume a game without losing pending effects or turn information.
- Keep private information private, including from the online room host.
- Test rule boundaries and all supported player counts.
