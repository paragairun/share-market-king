package in.sharemarketking.game

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Versioned, lossless serialization for a complete authoritative offline game.
 * Online clients must still receive GameEngine.viewForPlayer(), never this snapshot.
 */
object GameStateCodec {
    const val CURRENT_SCHEMA_VERSION = 1

    private val json = Json {
        encodeDefaults = true
        explicitNulls = true
        ignoreUnknownKeys = false
    }

    @Serializable
    private data class SaveEnvelope(
        val schemaVersion: Int,
        val state: GameState
    )

    fun encode(state: GameState): String =
        json.encodeToString(SaveEnvelope(CURRENT_SCHEMA_VERSION, state))

    fun decode(serialized: String): GameState {
        val envelope = json.decodeFromString<SaveEnvelope>(serialized)
        require(envelope.schemaVersion == CURRENT_SCHEMA_VERSION) {
            "Unsupported saved-game schema version: ${envelope.schemaVersion}"
        }
        return envelope.state
    }
}
