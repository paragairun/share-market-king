package sharemarketking.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class MixedCardDeckTest {

    @Test
    fun `combined inventory has every approved physical card quantity`() {
        val small = MarketCardDecks.mixedCardInstances(2)
        assertEquals(140, small.size)
        assertEquals(124, small.count { it.sharePriceCard != null })
        assertEquals(8, small.count { it.currencyCard != null })
        assertEquals(8, small.count { it.specialCardType != null })

        val large = MarketCardDecks.mixedCardInstances(10)
        assertEquals(280, large.size)
        assertEquals(248, large.count { it.sharePriceCard != null })
        assertEquals(16, large.count { it.currencyCard != null })
        assertEquals(16, large.count { it.specialCardType != null })
        assertEquals(large.size, large.map { it.cardId }.distinct().size)
    }

    @Test
    fun `ten mixed cards are dealt privately to every player`() {
        val players = listOf(PlayerState(PlayerId("p1")), PlayerState(PlayerId("p2")), PlayerState(PlayerId("p3")))
        val state = GameEngine.startMixedGame(
            GameState(players = players),
            MarketCardDecks.mixedCardInstances(3).reversed()
        )

        assertEquals(listOf(10, 10, 10), state.players.map { it.dealtCards.size })
        assertEquals(110, state.mixedCardDrawPile.size)
        assertEquals(0, state.mixedCardDiscardPile.size)
        assertEquals(30, state.players.flatMap { it.dealtCards }.map { it.cardId }.distinct().size)
        val p1 = GameEngine.viewForPlayer(state, PlayerId("p1"))
        val p2 = GameEngine.viewForPlayer(state, PlayerId("p2"))
        assertEquals(10, p1.ownDealtCards.size)
        assertEquals(10, p2.ownDealtCards.size)
        assertEquals(state, GameStateCodec.decode(GameStateCodec.encode(state)))
        assertTrue(p1.ownDealtCards.all { it.ownerId == PlayerId("p1") })
        assertTrue(p2.ownDealtCards.all { it.ownerId == PlayerId("p2") })
        assertNotEquals(p1.ownDealtCards.map { it.cardId }, p2.ownDealtCards.map { it.cardId })
    }

    @Test
    fun `settlement resolves dealt currency and expires unused special cards before redeal`() {
        val players = listOf(PlayerState(PlayerId("p1")), PlayerState(PlayerId("p2")))
        var state = GameEngine.startMixedGame(
            GameState(players = players),
            MarketCardDecks.mixedCardInstances(2).shuffled()
        )
        repeat(6) {
            state = (GameEngine.apply(state, GameCommand.Pass) as CommandResult.Accepted).state
        }
        assertEquals(GamePhase.SETTLEMENT, state.phase)
        val expectedCurrencyNet = state.players.flatMap { it.dealtCards }.mapNotNull { it.currencyCard }.sumOf { it.percentage }

        state = GameEngine.beginSettlementCardReview(state)
        assertEquals(0, state.mixedCardDiscardPile.size)
        assertEquals(expectedCurrencyNet, state.revealedCurrencyCards.sumOf { it.percentage })
        assertTrue(state.players.all { it.dealtCards.size == 10 })

        Company.entries.forEach { company ->
            state = (GameEngine.apply(state, GameCommand.ResolveCompanyCardReview(company, null, null)) as CommandResult.Accepted).state
        }
        state = GameEngine.applyReviewedSharePriceMovements(state)
        state = GameEngine.applyDealtCurrencyCards(state)
        assertEquals(expectedCurrencyNet, state.currencyCardNetPercentage)
        state = GameEngine.completeSpecialSettlementEffects(state)
        assertEquals(20, state.mixedCardDiscardPile.size)
        assertTrue(state.players.all { it.dealtCards.isEmpty() && it.specialCards.isEmpty() })
        state = GameEngine.recordMarketHistory(state)

        val recycled = GameEngine.mixedCardsAvailableForNextPeriod(state)
        assertEquals(140, recycled.size)
        state = GameEngine.beginNextMixedBargainPeriod(state, recycled.reversed())
        assertEquals(listOf(10, 10), state.players.map { it.dealtCards.size })
        assertEquals(120, state.mixedCardDrawPile.size)
        assertEquals(0, state.mixedCardDiscardPile.size)
        assertEquals(140, (state.players.flatMap { it.dealtCards } + state.mixedCardDrawPile).map { it.cardId }.distinct().size)
    }
}
