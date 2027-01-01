package sharemarketking.network

import sharemarketking.game.GameCommand
import sharemarketking.game.PlayerId
import java.security.SecureRandom
import java.util.UUID

/**
 * Binds authenticated transport connections to game identities.
 *
 * Callers must pass only a connection ID obtained from the transport. They must
 * never deserialize an actor/player ID from a client command and trust it.
 */
class AuthenticatedSessionGateway(
    private val session: HostSession,
    roomId: String,
    credentials: Collection<RoomCredential>,
    private val reconnectWindow: ReconnectWindow = ReconnectWindow(),
    random: SecureRandom = SecureRandom()
) {
    private val authenticator = RoomAuthenticator(roomId, credentials, random)
    private val playerIds = credentials.map { PlayerId(it.playerId) }.toSet()
    private val pendingChallenges = mutableMapOf<String, RoomChallenge>()
    private val playerByConnection = mutableMapOf<String, PlayerId>()
    private val connectionByPlayer = mutableMapOf<PlayerId, String>()
    private val expiredPlayers = linkedSetOf<PlayerId>()

    init {
        require(playerIds.size == credentials.size) { "Duplicate player IDs." }
    }

    @Synchronized
    fun issueChallenge(connectionId: String, playerId: String, nowMillis: Long): RoomChallenge {
        require(connectionId.isNotBlank())
        check(connectionId !in playerByConnection) { "Connection is already authenticated." }
        val id = PlayerId(playerId)
        check(id in playerIds) { "Player is not part of this session." }
        check(connectionByPlayer[id] == null) { "Player is already connected." }
        return authenticator.issueChallenge(playerId, nowMillis).also {
            pendingChallenges[connectionId] = it
        }
    }

    /** Returns a private player snapshot only after successful connection authentication. */
    @Synchronized
    fun authenticate(
        connectionId: String,
        proof: String,
        nowMillis: Long
    ): AuthenticatedPlayerSnapshot? {
        val challenge = pendingChallenges.remove(connectionId) ?: return null
        val playerId = authenticator.authenticate(challenge, proof, nowMillis)?.let(::PlayerId) ?: return null
        if (connectionId in playerByConnection || connectionByPlayer.containsKey(playerId)) return null
        if (!reconnectWindow.reconnect(playerId.value, nowMillis)) return null
        expiredPlayers.remove(playerId)
        playerByConnection[connectionId] = playerId
        connectionByPlayer[playerId] = connectionId
        return AuthenticatedPlayerSnapshot(
            playerId = playerId,
            revision = session.currentRevision(),
            playerView = session.viewFor(playerId)
        )
    }

    @Synchronized
    fun disconnect(connectionId: String, nowMillis: Long) {
        pendingChallenges.remove(connectionId)
        val playerId = playerByConnection.remove(connectionId) ?: return
        if (connectionByPlayer[playerId] == connectionId) connectionByPlayer.remove(playerId)
        reconnectWindow.markDisconnected(playerId.value, nowMillis)
    }

    /** Commands are attributed from the authenticated socket binding, never client actor data. */
    @Synchronized
    fun submit(connectionId: String, commandId: String, command: GameCommand): SessionReply {
        val playerId = playerByConnection[connectionId]
            ?: return SessionReply(commandId, false, "UNAUTHENTICATED_CONNECTION", session.currentRevision(), null)
        val reply = session.submit(ClientCommandEnvelope(commandId, playerId, command))
        if (reply.accepted) applyExpiredActiveTurnPasses()
        return reply
    }

    /**
     * Expires reconnect windows and auto-passes an expired player if their turn is
     * currently active. Expired players are also auto-passed if their turn becomes
     * active after a later command.
     */
    @Synchronized
    fun expireDisconnectedPlayers(nowMillis: Long): List<PlayerId> {
        val newlyExpired = reconnectWindow.expire(nowMillis).map(::PlayerId)
        expiredPlayers.addAll(newlyExpired)
        applyExpiredActiveTurnPasses()
        return newlyExpired
    }

    @Synchronized
    fun isAuthenticated(connectionId: String): Boolean = connectionId in playerByConnection

    private fun applyExpiredActiveTurnPasses() {
        while (true) {
            val activePlayer = playerIds.firstOrNull { playerId ->
                session.viewFor(playerId).activePlayerId == playerId
            } ?: return
            if (activePlayer !in expiredPlayers) return
            val reply = session.submit(
                ClientCommandEnvelope(
                    commandId = "disconnect-auto-pass-${UUID.randomUUID()}",
                    actorId = activePlayer,
                    command = GameCommand.Pass
                )
            )
            if (!reply.accepted) return
            expiredPlayers.remove(activePlayer)
        }
    }
}

data class AuthenticatedPlayerSnapshot(
    val playerId: PlayerId,
    val revision: Long,
    val playerView: sharemarketking.game.PlayerGameView
)
