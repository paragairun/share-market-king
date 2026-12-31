package in.sharemarketking.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GameStateCodecTest {
    @Test
    fun roundTripsCompleteStartedGameWithoutLosingPrivateOrPendingState() {
        val players = listOf(
            PlayerState(
                id = PlayerId("player_1"),
                cash = 425,
                holdings = Company.entries.associateWith { if (it == Company.IDEA) 5 else 0 },
                specialCards = mapOf(SpecialCardType.LOAN_STOCK_MATURED to 1),
                displayName = "Aarav"
            ),
            PlayerState(PlayerId("player_2"))
        )
        val started = GameEngine.startGame(
            GameState(players = players, configuredBargainPeriods = 9),
            MarketCardDecks.sharePriceCardInstances(2).reversed()
        )

        val restored = GameStateCodec.decode(GameStateCodec.encode(started))

        assertEquals(started, restored)
        assertEquals(10, restored.players.first().informationCards.size)
        assertTrue(restored.sharePriceDrawPile.isNotEmpty())
        assertEquals(1, restored.players.first().cardsOf(SpecialCardType.LOAN_STOCK_MATURED))
        assertEquals("Aarav", restored.players.first().displayName)
    }

    @Test
    fun rejectsUnsupportedSaveSchemaVersion() {
        val state = GameEngine.startGame(
            GameState(players = listOf(PlayerState(PlayerId("one")), PlayerState(PlayerId("two"))))
        )
        val encoded = GameStateCodec.encode(state).replace(
            "\"schemaVersion\":1",
            "\"schemaVersion\":99"
        )

        assertFailsWith<IllegalArgumentException> { GameStateCodec.decode(encoded) }
    }
}
