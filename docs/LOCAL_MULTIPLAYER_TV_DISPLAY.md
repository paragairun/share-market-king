# Local Multiplayer and TV Trading Floor

## Product behaviour

- Support 2–10 people playing in the same physical location.
- A host phone owns the authoritative `GameState` and is the only device that applies game commands.
- Each player joins from their own phone and receives only `GameEngine.viewForPlayer(state, playerId)`.
- A TV is a read-only spectator display. It never joins as a player and never receives private player data.
- The public display contains the seven company rows, current prices, latest movement, insolvency state, all player names and share counts, and shared market history.
- Cash, portfolio valuations, private cards and personal transaction histories must never be included in the TV projection.
- Losing the TV connection must not stop or pause the game.

## Architecture boundaries

### Rules and session authority

`core/game` remains the only implementation of game rules. `core/network` owns transport-neutral session messages and the in-memory authoritative host-session boundary. Android transports deliver typed messages to this boundary; they do not implement trading rules.

A client command carries a stable `commandId` and typed `GameCommand`; it does not carry an actor ID. The host derives the actor exclusively from the authenticated socket binding, validates the active turn or relevant settlement role, applies the command once, advances a monotonically increasing revision, and returns a player-scoped `PlayerGameView`. A repeated identical command ID returns its original response. Reusing an ID for a different payload is rejected.

The full `GameState` is host-internal and must never be a client or TV payload. Host-only settlement orchestration also updates this same authoritative session; it must not create a second competing game state.

### Public TV projection

`PublicTradingFloorView` is a separate DTO built from public market state and public holdings only. It intentionally has no fields for cash, portfolios, private cards or personal histories. The future Android `Presentation` renderer will consume this DTO, not `GameState` or `PlayerGameView`.

### Transport adapters

The session protocol is transport-neutral. Planned Android adapters:

1. Wi-Fi Direct discovery/group formation using `WifiP2pManager`.
2. A local TCP session channel over the formed Wi-Fi Direct group, with framed, versioned messages and reconnect/resume support.
3. Optional local Wi-Fi/LAN transport using the same protocol when users are on a common access point.
4. A projection adapter for compatible Android wireless displays and supported Cast receivers.

Wi-Fi Direct and Google Cast are independent radio/network use cases. The app must detect capability and report whether concurrent operation is supported on the current device; it must not assume every phone can maintain both connections. A local Wi-Fi/LAN mode is the alternative when a compatible TV receiver needs the same access point.

## TV projection compatibility

Projection support is capability-based, not brand-based:

- Android presentation displays (including compatible wireless-display receivers) can be used through Android's display APIs when the OS exposes a presentation display.
- Google Cast requires a Cast-compatible receiver and a sender/receiver integration. It is not equivalent to arbitrary screen mirroring.
- If no supported receiver is available, explain that TV projection is unavailable. Do not require or suggest an extra phone/tablet as the display endpoint.
- The host app must keep game controls and private screens separate from the TV presentation. Do not mirror the entire host UI as the normal path.
- Projection loss is non-fatal; the host game continues and can reconnect.

No single wireless projection protocol is supported by every Android TV or phone. The app should expose only methods actually available at runtime and provide clear compatibility messaging.

## Android permissions and lifecycle

The Android Wi-Fi Direct adapter must request only the permissions required for the OS version and its actual discovery behaviour. It must handle runtime permission denial, Wi-Fi disabled, unsupported hardware, group-owner changes, peer loss, activity/process recreation and connection timeouts. Discovery receivers must be registered and unregistered with lifecycle-safe ownership.

## Delivery stages

1. **Transport-neutral protocol foundation — implemented:** typed serializable commands, host-side actor validation, command idempotency, per-player snapshots and a separate public Trading Floor projection.
2. **Wi-Fi Direct transport — implemented as a transport adapter:** peer discovery, host group formation, join flow, framed TCP sockets and per-connection send/broadcast/disconnect callbacks. The adapter accepts up to nine remote sockets (ten total people including the host) and rejects frames larger than 1 MiB.
3. **Authenticated socket coordinator — implementation in progress:** Android now has a coordinator that creates per-player 256-bit invitations, binds the HMAC challenge/proof protocol to Wi-Fi Direct sockets, attributes commands to the authenticated connection, emits private snapshots per connected player, emits a separate public-floor update, and runs reconnect-expiry/auto-Pass checks. The host-only command and settlement-transition APIs update the same revisioned `HostSession`. Unit tests cover host command submission and revisioned host transitions.
4. **Player experience integration — not yet complete:** host room creation UI, invitation/QR sharing, join UI, permission flow, private player screens, full command coverage, reconnect/resume presentation and physical-device testing.
5. **TV presentation — not yet implemented:** dedicated landscape spectator UI, display discovery, projection lifecycle, capability checks and reconnect without game interruption.
6. **Alternate LAN transport and compatibility validation — not yet implemented:** same protocol over a common access point; test Wi-Fi Direct plus TV projection across representative Android devices and receivers.

The coordinator is not yet wired into the app's visible home/setup/game screens. Do not describe multiplayer as playable until the player experience stage is complete and phone-to-phone testing passes.

Each stage must preserve the approved `docs/GAME_SPEC.md` rules and existing offline Pass & Play mode.
