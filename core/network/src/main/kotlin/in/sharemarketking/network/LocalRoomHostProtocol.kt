package sharemarketking.network

/**
 * Application-level host protocol adapter. Transport connection IDs are supplied only
 * by the socket layer; player identity is established by the one-time HMAC handshake.
 */
class LocalRoomHostProtocol(
    private val gateway: AuthenticatedSessionGateway,
    private val session: HostSession
) {
    fun receive(connectionId: String, message: LocalRoomMessage, nowMillis: Long): LocalRoomMessage =
        when (message) {
            is LocalRoomMessage.Hello -> handleHello(connectionId, message, nowMillis)
            is LocalRoomMessage.Proof -> handleProof(connectionId, message, nowMillis)
            is LocalRoomMessage.Command -> handleCommand(connectionId, message)
            is LocalRoomMessage.Heartbeat -> {
                if (!gateway.isAuthenticated(connectionId)) {
                    LocalRoomMessage.Error("UNAUTHENTICATED_CONNECTION", "Authenticate before sending heartbeats.")
                } else {
                    LocalRoomMessage.HeartbeatAck(message.sentAtMillis, nowMillis)
                }
            }
            else -> LocalRoomMessage.Error("UNEXPECTED_MESSAGE", "This message is not valid from a player.")
        }

    fun disconnected(connectionId: String, nowMillis: Long) =
        gateway.disconnect(connectionId, nowMillis)

    fun expireDisconnectedPlayers(nowMillis: Long) =
        gateway.expireDisconnectedPlayers(nowMillis)

    fun publicTradingFloor(): LocalRoomMessage.PublicFloor =
        LocalRoomMessage.PublicFloor(session.publicTradingFloor())

    private fun handleHello(
        connectionId: String,
        message: LocalRoomMessage.Hello,
        nowMillis: Long
    ): LocalRoomMessage {
        if (message.protocolVersion != LocalRoomMessage.CURRENT_VERSION) {
            return LocalRoomMessage.Error("UNSUPPORTED_PROTOCOL", "Update Share Market King to join this room.")
        }
        return runCatching {
            val challenge = gateway.issueChallenge(connectionId, message.playerId, nowMillis)
            LocalRoomMessage.Challenge(
                roomId = challenge.roomId,
                playerId = challenge.playerId,
                nonce = challenge.nonce,
                issuedAtMillis = challenge.issuedAtMillis
            )
        }.getOrElse {
            LocalRoomMessage.Error("ROOM_JOIN_REJECTED", it.message ?: "This invitation cannot join the room.")
        }
    }

    private fun handleProof(
        connectionId: String,
        message: LocalRoomMessage.Proof,
        nowMillis: Long
    ): LocalRoomMessage {
        val snapshot = gateway.authenticate(connectionId, message.value, nowMillis)
            ?: return LocalRoomMessage.Error("AUTHENTICATION_FAILED", "The invitation is invalid, expired or already in use.")
        return LocalRoomMessage.Authenticated(
            playerId = snapshot.playerId.value,
            revision = snapshot.revision,
            playerView = snapshot.playerView
        )
    }

    private fun handleCommand(
        connectionId: String,
        message: LocalRoomMessage.Command
    ): LocalRoomMessage {
        if (message.commandId.isBlank() || message.commandId.length > 128) {
            return LocalRoomMessage.Error("INVALID_COMMAND_ID", "The command identifier is invalid.")
        }
        return LocalRoomMessage.Reply(
            gateway.submit(connectionId, message.commandId, message.command)
        )
    }
}
