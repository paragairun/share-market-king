package sharemarketking.app.multiplayer

import sharemarketking.game.GameCommand

/**
 * Identity supplied by the authentication layer.
 *
 * authUserId must be a verified, stable server-issued account UID. A local
 * device profile UUID must never be passed here as a substitute.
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
    ALREADY_IN_ANOTHER_SLOT,
    NOT_AUTHENTICATED,
    NOT_HOST,
    ROOM_NOT_WAITING,
    NETWORK_UNAVAILABLE,
    UNKNOWN
}

/**
 * Backend boundary for code-based multiplayer.
 *
 * Supabase will implement this contract later. The repository is responsible
 * for atomic room-code allocation, membership validation, realtime roster
 * updates and relaying player commands. The room code is never treated as
 * player identity or as sufficient authorization on its own.
 *
 * Game authority remains with the host: the backend authenticates and routes
 * commands, while the host validates and applies them to the single
 * authoritative GameState. Private PlayerGameView data must only be delivered
 * to its owning authenticated account; public Trading Floor data is separate.
 */
interface MultiplayerRoomRepository {
    suspend fun createRoom(
        host: AuthenticatedPlayerIdentity,
        settings: MultiplayerRoomSettings
    ): RoomOperationResult

    suspend fun joinRoom(
        code: RoomCode,
        player: AuthenticatedPlayerIdentity
    ): RoomOperationResult

    suspend fun getRoom(
        code: RoomCode,
        requestingAuthUserId: String
    ): RoomOperationResult

    fun observeRoom(
        roomId: String,
        listener: RoomUpdateListener
    ): AutoCloseable

    /** Called by a host client when an authenticated player submits a command. */
    suspend fun relayCommandToHost(
        roomId: String,
        playerAuthUserId: String,
        command: GameCommand
    ): RoomCommandResult

    /** Host-only transition to the playing state. */
    suspend fun startGame(
        roomId: String,
        hostAuthUserId: String
    ): RoomOperationResult

    suspend fun leaveRoom(
        roomId: String,
        playerAuthUserId: String
    ): RoomOperationResult
}

interface RoomUpdateListener {
    fun onRoomChanged(room: MultiplayerRoom)
    fun onCommandFromPlayer(playerAuthUserId: String, command: GameCommand)
    fun onRoomFailure(reason: RoomFailure)
}

sealed interface RoomCommandResult {
    data object AcceptedForDelivery : RoomCommandResult
    data class Rejected(val reason: RoomFailure) : RoomCommandResult
}
