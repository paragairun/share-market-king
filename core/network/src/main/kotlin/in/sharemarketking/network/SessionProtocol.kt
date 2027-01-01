package sharemarketking.network

import kotlinx.serialization.Serializable
import sharemarketking.game.GameCommand
import sharemarketking.game.PlayerGameView
import sharemarketking.game.PlayerId

/**
 * A player command sent to the authoritative host. The command ID is generated once
 * by the client and reused for retries, so reconnects cannot execute it twice.
 */
@Serializable
data class ClientCommandEnvelope(
    val commandId: String,
    val actorId: PlayerId,
    val command: GameCommand
)

/**
 * The only game-state payload sent to a player. It is always scoped to that player;
 * the authoritative GameState is deliberately not part of the wire protocol.
 */
@Serializable
data class SessionReply(
    val commandId: String,
    val accepted: Boolean,
    val rejectionCode: String? = null,
    val revision: Long,
    val playerView: PlayerGameView?
)
