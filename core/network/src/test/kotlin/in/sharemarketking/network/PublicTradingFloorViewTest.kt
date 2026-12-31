package sharemarketking.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import sharemarketking.game.GameEngine
import sharemarketking.game.GameState
import sharemarketking.game.MarketCardDecks
import sharemarketking.game.PlayerId
import sharemarketking.game.PlayerState

class PublicTradingFloorViewTest {
    @Test
    fun publicFloorIncludesEveryPlayersHoldingsButNoPrivatePortfolioData() {
        val players = listOf(
            PlayerState(PlayerId("p1"), cash = 700, displayName = "One"),
            PlayerState(PlayerId("p2"), cash = 300, displayName = "Two")
        )
        val state = GameEngine.startMixedGame(
            GameState(players = players),
            MarketCardDecks.mixedCardInstances(players.size).shuffled()
        )
        val floor = HostSession(state).publicTradingFloor()

        assertEquals(7, floor.companies.size)
        assertTrue(floor.companies.all { it.holdings.size == 2 })
        assertEquals(setOf("One", "Two"), floor.companies.first().holdings.map { it.displayName }.toSet())
        assertFalse(floor.toString().contains("700"))
        assertFalse(floor.toString().contains("300"))
        assertFalse(floor.toString().contains("ownPortfolio"))
    }
}
