# Architecture

## Core boundary

The game rules engine is the sole authority for game state transitions. Android UI, AI decision-making, Pass & Play and online transport must call the same engine. None may implement a second version of a rule.

## Intended modules

- `app`: Android lifecycle, navigation, Compose screens, platform integrations.
- `core/game`: pure Kotlin domain model, commands, validation, deterministic state transitions, settlement and rule tests.
- `core/storage`: save/resume persistence and versioned serialization.
- `core/network`: online room protocol, authoritative action submission and reconnect handling.
- `core/ai`: strategy selection that submits ordinary game commands to the shared engine.

Modules may be introduced incrementally. The rules engine remains independent of Android APIs.

## State transition model

1. A player or system actor proposes a typed game command.
2. The rules engine validates the command against the current state and phase.
3. A valid command produces one authoritative state transition and an event record.
4. Invalid commands leave state and transaction allowances unchanged.
5. Commands carry stable identifiers so retries after reconnect cannot execute a transaction twice.

## Privacy and multiplayer

Private information cards and private player records must be partitioned by player. The room host must not gain access to another player's private cards through host privileges or shared state payloads.

## Persistence

Save/resume must include cash, holdings, market prices, insolvency, decks and cards, period and round, active player, remaining transactions, roles, histories, pending effects and game configuration.

## Quality gates

- Unit-test the pure rules engine.
- Cover every company, card family, player-count range and insolvency/recovery path.
- Test duplicate command delivery and reconnect behaviour.
- Keep UI tests separate from domain-rule tests.


## Player-scoped visibility boundary

`GameState` is the authoritative internal state and must never be serialized wholesale to an online client or exposed to the room host. Use `GameEngine.viewForPlayer(state, viewerId)` to create a `PlayerGameView`. It includes public company/market data and player identities, but only the requesting player's portfolio, special-card counts, private information cards, and transaction history. Draw/discard piles and other players' private data are excluded. Online transport and persistence adapters must preserve this boundary.


## Combined physical card deck

The approved dealing rule is implemented as one shuffled physical inventory containing every share-price, currency and special card. For 2–6 players the inventory contains 124 share-price cards, 8 currency cards and 8 special cards (140 total); for 7–10 players it contains 248 share-price cards, 16 currency cards and 16 special cards (280 total). Exactly ten cards are dealt privately to each player at the beginning of each Bargain Period, from the same shuffled deck.

Each physical card has a stable ID and exists in exactly one location: a player's private hand, the common draw pile or the common discard pile. Settlement reveals only the share-price and currency cards needed for their respective stages. Share Suspended cards remain available until the post-currency special-effects stage is closed. At that point all remaining cards in every hand—including unused special cards—expire into the common discard pile. The complete inventory is shuffled and dealt again for the next Bargain Period. Currency settlement uses only currency cards actually dealt to players; it never creates a separate settlement deck.

The player-scoped view exposes only the requesting player's ten-card hand. The authoritative snapshot persists all physical card IDs, ownership, draw/discard piles and revealed currency cards for lossless resume.

## Offline save and resume

The pure Kotlin `GameStateCodec` stores the complete authoritative `GameState` in a versioned schema envelope. The Android Pass & Play app persists that snapshot locally after state changes and offers a resume action from the home screen. A resumed bargaining game returns through the privacy handover screen; a game already in settlement or completed resumes directly at that phase. Unsupported or unreadable save data is discarded rather than partially restored.

This local offline snapshot is not an online-client payload. Online clients must continue to receive only `GameEngine.viewForPlayer(state, viewerId)`.

## Player display names

Each player has a persistent display name separate from the stable internal `PlayerId`. Pass & Play setup collects names, and the handover, active-turn, settlement ownership and final-score screens display them. The safe online `PlayerGameView` exposes public player IDs and display names while continuing to omit other players' portfolios, private cards and personal transaction histories.
