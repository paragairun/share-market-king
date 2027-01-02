package sharemarketking.app.multiplayer

import sharemarketking.game.GameCommand

/**
 * Public player identity resolved from the active authenticated session.
 *
 * authUserId must be a verified, stable server-issued account UID. A local
 * device profile UUID must never be used as a substitute. Implementations
 * must derive the UID from the verified auth session, not trust a UID supplied
 * by a screen or caller.
 */
data class AuthenticatedPlayerIdentity(
    val authUserId: String,
    val displayName: String,
    val avatarId: String,
    val photoUrl: String? = null
) {
    init {
        require(authUserId.isNotBlank()) { "An authenticated account UID is required." }
        require(displayName.isNotBlank()) { "A player display name is required." }
    }
}

data class MultiplayerRoomSettings(
    val totalPlayers: Int,
    val bargainPeriods: Int
) {
    init {
        require(totalPlayers in 2..10) { "A room must have between 2 and 10 players." }
        require(bargainPeriods in 3..15) { "Bargain periods must be between 3 and 15." }
    }
}

data class RoomPlayer(
    val authUserId: String,
    val displayName: String,
    val avatarId: String,
    val photoUrl: String? = null,
    val isHost: Boolean = false
)

enum class MultiplayerRoomStatus {
    WAITING,
    IN_PROGRESS,
    COMPLETED,
    EXPIRED
}

data class MultiplayerRoom(
    val roomId: String,
    val code: RoomCode,
    val hostAuthUserId: String,
    val players: List<RoomPlayer>,
    val settings: MultiplayerRoomSettings,
    val status: MultiplayerRoomStatus
) {
    init {
        require(roomId.isNotBlank())
        require(hostAuthUserId.isNotBlank())
        require(players.map { it.authUserId }.distinct().size == players.size) {
            "An authenticated account can occupy only one player slot in a room."
        }
        require(players.any { it.authUserId == hostAuthUserId && it.isHost }) {
            "The host slot must belong to the authenticated host."
        }
    }
}

sealed interface RoomOperationResult {
    data class Success(val room: MultiplayerRoom) : RoomOperationResult
    data class Failure(val reason: RoomFailure) : RoomOperationResult
}

enum class RoomFailure {
    INVALID_CODE,
    ROOM_NOT_FOUND,
    ROOM_EXPIRED,
    ROOM_FULL,
    ALREADY_JOINED,
    NOT_AUTHENTICATED,
    NOT_HOST,
    ROOM_NOT_WAITING,
    RATE_LIMITED,
    NETWORK_UNAVAILABLE,
    UNKNOWN
}

/**
 * Backend boundary for code-based multiplayer.
 *
 * Supabase will implement this contract later. Every operation resolves the
 * current player from the verified authentication session; callers cannot
 * supply or impersonate another player's UID. The backend handles atomic
 * room-code allocation, membership validation, realtime roster updates and
 * command delivery. A room code is never authentication or authorization.
 *
 * Game authority remains with the host: the backend routes authenticated
 * commands to the host, which validates and applies them to the single
 * authoritative GameState. Private PlayerGameView data is delivered only to
 * its owning authenticated account; public Trading Floor data is separate.
 */
interface MultiplayerRoomRepository {
    /** Creates a room and registers the signed-in player as its host. */
    suspend fun createRoom(settings: MultiplayerRoomSettings): RoomOperationResult

    /** Joins the room as the currently signed-in player. */
    suspend fun joinRoom(code: RoomCode): RoomOperationResult

    /** Returns room details only if the signed-in player is a member. */
    suspend fun getRoom(code: RoomCode): RoomOperationResult

    fun observeRoom(
        roomId: String,
        listener: RoomUpdateListener
    ): AutoCloseable

    /** Relays the current signed-in player's command to the host. */
    suspend fun relayCommandToHost(
        roomId: String,
        command: GameCommand
    ): RoomCommandResult

    /** Host-only transition to the playing state, checked against the auth session. */
    suspend fun startGame(roomId: String): RoomOperationResult

    /** Leaves the room as the current signed-in player. */
    suspend fun leaveRoom(roomId: String): RoomOperationResult
}

interface RoomUpdateListener {
    fun onRoomChanged(room: MultiplayerRoom)

    /** The sender UID is attached by the trusted backend, never by the client. */
    fun onCommandFromPlayer(playerAuthUserId: String, command: GameCommand)

    fun onRoomFailure(reason: RoomFailure)
}

sealed interface RoomCommandResult {
    data object AcceptedForDelivery : RoomCommandResult
    data class Rejected(val reason: RoomFailure) : RoomCommandResult
}
