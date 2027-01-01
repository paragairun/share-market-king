package sharemarketking.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import sharemarketking.game.GameCommand
import sharemarketking.game.PlayerGameView

/**
 * Versioned socket protocol. Invitation secrets are deliberately absent: clients prove
 * possession with an HMAC over the one-time challenge and never transmit the secret.
 * Actor identity is also absent from command messages; the host derives it from the
 * authenticated transport connection.
 */
@Serializable
sealed interface LocalRoomMessage {
    @Serializable
    @SerialName("hello")
    data class Hello(val protocolVersion: Int = CURRENT_VERSION, val playerId: String) : LocalRoomMessage

    @Serializable
    @SerialName("challenge")
    data class Challenge(
        val protocolVersion: Int = CURRENT_VERSION,
        val roomId: String,
        val playerId: String,
        val nonce: String,
        val issuedAtMillis: Long
    ) : LocalRoomMessage

    @Serializable
    @SerialName("proof")
    data class Proof(val value: String) : LocalRoomMessage

    @Serializable
    @SerialName("authenticated")
    data class Authenticated(
        val playerId: String,
        val revision: Long,
        val playerView: PlayerGameView
    ) : LocalRoomMessage

    @Serializable
    @SerialName("command")
    data class Command(
        val commandId: String,
        val command: GameCommand
    ) : LocalRoomMessage

    @Serializable
    @SerialName("reply")
    data class Reply(val value: SessionReply) : LocalRoomMessage

    @Serializable
    @SerialName("heartbeat")
    data class Heartbeat(val sentAtMillis: Long) : LocalRoomMessage

    @Serializable
    @SerialName("heartbeat_ack")
    data class HeartbeatAck(val sentAtMillis: Long, val hostTimeMillis: Long) : LocalRoomMessage

    @Serializable
    @SerialName("public_floor")
    data class PublicFloor(val value: PublicTradingFloorView) : LocalRoomMessage

    @Serializable
    @SerialName("error")
    data class Error(val code: String, val message: String) : LocalRoomMessage

    companion object {
        const val CURRENT_VERSION = 2
        private val json = Json {
            classDiscriminator = "type"
            ignoreUnknownKeys = false
            encodeDefaults = true
        }

        fun encode(message: LocalRoomMessage): ByteArray =
            json.encodeToString<LocalRoomMessage>(message).encodeToByteArray()

        fun decode(payload: ByteArray): LocalRoomMessage =
            json.decodeFromString<LocalRoomMessage>(payload.decodeToString())
    }
}
