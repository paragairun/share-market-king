package sharemarketking.app.multiplayer

import java.security.SecureRandom

/**
 * A short, user-entered room locator. It identifies a room only; it never
 * authenticates a player or grants permission to occupy a player slot.
 */
@JvmInline
value class RoomCode private constructor(val value: String) {
    override fun toString(): String = value

    companion object {
        private const val LENGTH = 4
        private val random = SecureRandom()

        /** Accept exactly four ASCII numeric characters, preserving leading zeroes. */
        fun parse(input: String): RoomCode? {
            val normalized = input.trim()
            if (normalized.length != LENGTH || normalized.any { it !in '0'..'9' }) return null
            return RoomCode(normalized)
        }

        /** Generates a display-ready code such as 0472. */
        fun generate(): RoomCode {
            val digits = random.nextInt(10_000).toString().padStart(LENGTH, '0')
            return RoomCode(digits)
        }
    }
}
