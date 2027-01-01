package sharemarketking.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/**
 * One-way spectator protocol used only between the host phone and the TV receiver.
 * The only game payload this protocol can carry is PublicTradingFloorView.
 */
@Serializable
sealed interface TvDisplayMessage {
    @Serializable
    @SerialName("hello")
    data class Hello(val protocolVersion: Int = CURRENT_VERSION, val pin: String) : TvDisplayMessage

    @Serializable
    @SerialName("accepted")
    data object Accepted : TvDisplayMessage

    @Serializable
    @SerialName("rejected")
    data class Rejected(val reason: String) : TvDisplayMessage

    @Serializable
    @SerialName("public_floor")
    data class PublicFloor(val value: PublicTradingFloorView) : TvDisplayMessage

    companion object {
        const val CURRENT_VERSION = 1
        private val json = Json {
            classDiscriminator = "type"
            ignoreUnknownKeys = false
            encodeDefaults = true
        }

        fun encode(message: TvDisplayMessage): String =
            json.encodeToString<TvDisplayMessage>(message)

        fun decode(value: String): TvDisplayMessage =
            json.decodeFromString<TvDisplayMessage>(value)
    }
}
