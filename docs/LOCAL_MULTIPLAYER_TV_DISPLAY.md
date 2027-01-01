# Local Multiplayer and TV Trading Floor

## Product behaviour

- Local games support 2–10 people, with one host phone as the sole authoritative game-state owner.
- Every joining phone is authenticated with its own private invitation credential and receives only its own `PlayerGameView`.
- All player actions are sent as typed commands. The host derives player identity from the authenticated socket, validates the turn/role, applies the command once and returns a private snapshot.
- Offline Pass & Play remains available as a separate mode.
- The TV is spectator-only and consumes only `PublicTradingFloorView`; it never receives cash, private cards, personal histories or full `GameState`.

## Implemented Android multiplayer path

- Host setup creates a 2–10 player mixed-deck game, with the host as player 1.
- The host creates one private invitation per remote player. Each invitation can be copied and shared individually.
- Joining phones paste their invitation, discover the host over Wi-Fi Direct and authenticate using the HMAC challenge/proof protocol.
- The existing Wi-Fi Direct TCP transport supports up to nine remote phones, length-prefixed frames and per-connection send/receive callbacks.
- The remote screen renders the player's own cash, holdings, special cards, dealt cards, public market and turn state. It submits Buy, Sell, Pass, Loan Stock Matured, Rights Issue response, Debenture redemption, settlement card review and optional Share Suspended commands to the host.
- Host-only settlement orchestration uses the same revisioned `HostSession`; it does not create a second game state.
- The host's settlement screen coordinates review, reviewed price movements, currency cards, optional Share Suspended completion and the next period.
- Disconnect expiry and auto-Pass are run by the host coordinator. The reconnect window remains 60 seconds.
- Repeated authenticated snapshot messages do not start duplicate heartbeat schedulers.
- A standalone Android TV companion app advertises itself over Android Network Service Discovery (DNS-SD) on the same Wi-Fi network. The host phone discovers the receiver, selects it and pairs using the six-digit PIN displayed on the TV.
- The host-to-TV TCP stream uses a dedicated versioned protocol whose only game payload is `PublicTradingFloorView`. The TV receiver renders company prices, movements, public holdings and market history. It never receives `GameState`, `PlayerGameView`, cash, private cards or personal transaction history.
- The earlier Android `Presentation` renderer remains available for external displays exposed by `DisplayManager.DISPLAY_CATEGORY_PRESENTATION`.

## Security boundaries

- Invitation secrets are never sent over the socket; clients prove possession using HMAC.
- Commands contain no actor ID. The host binds the authenticated socket to a player ID.
- Private snapshots are sent to the corresponding authenticated socket only.
- The TV renderer has no access to private DTOs or full game state.
- Host settlement transitions preserve player ordering and update the same authoritative state revision.

## Compatibility and explicit limitations

- Wi-Fi Direct requires Android hardware and OS support plus nearby-device permission. The app must report unsupported hardware or denied permission rather than silently falling back.
- Android Presentation projection is available only when the Android OS exposes a presentation display. This can cover compatible wireless-display receivers, but it is not a universal TV protocol.
- Google Cast is not used. The companion receiver uses local Wi-Fi DNS-SD discovery and a direct TCP connection; both devices must be on the same reachable LAN.
- The TV companion app must be installed and open on the Android TV before the host phone can discover it.
- Invitation sharing currently uses copyable invitation text; QR generation/scanning is not included.
- Android OS/device combinations may not permit Wi-Fi Direct and external TV projection concurrently. The TV controller reports presentation-display availability but does not guarantee simultaneous radio operation on every device.
- The UI and protocol require physical-device testing across Android versions before release. CI packaging is not a substitute for phone-to-phone, reconnect and TV testing.

## Validation gates

A multiplayer release is not complete until:
1. 2–10 physical Android phones can join one host room.
2. Every player's private cash, cards and history remain isolated.
3. Every approved game action and settlement decision is exercised over the host-authoritative protocol.
4. Disconnect/reconnect and the exact 60-second auto-Pass boundary are verified on devices.
5. Existing offline Pass & Play regression tests pass.
6. The TV companion APK installs and launches on Android TV, is discovered by the host over Wi-Fi, accepts the displayed pairing PIN and renders public market updates.
7. The TV connection is lost/re-established cleanly and disconnecting it never pauses the game.
8. Wi-Fi Direct multiplayer and the TV LAN connection are tested together on representative devices.

Do not describe unsupported Cast or LAN functionality as implemented.
