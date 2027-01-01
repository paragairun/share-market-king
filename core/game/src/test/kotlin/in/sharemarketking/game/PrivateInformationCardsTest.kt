package sharemarketking.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PrivateInformationCardsTest {
    private fun setup(playerCount: Int = 2) = GameState(
        players = (1..playerCount).map { PlayerState(PlayerId("p$it")) }
    )

    private fun fullySettled(state: GameState): GameState {
        var current = state.copy(
            phase = GamePhase.SETTLEMENT,
            round = 3
        )
        current = GameEngine.beginSettlementCardReview(current)
        Company.entries.forEach { company ->
            current = (GameEngine.apply(
                current,
                GameCommand.ResolveCompanyCardReview(company, null, null)
            ) as CommandResult.Accepted).state
        }
        current = GameEngine.applyReviewedSharePriceMovements(current)
        current = GameEngine.applyCurrencyCards(current, emptyList())
        current = GameEngine.completeSpecialSettlementEffects(current)
        return GameEngine.recordMarketHistory(current)
    }

    @Test
    fun `start deals ten private cards to every player and retains the rest`() {
        val initial = setup(4)
        val deck = MarketCardDecks.sharePriceCardInstances(4).reversed()
        val started = GameEngine.startGame(initial, deck)

        assertTrue(started.players.all { it.informationCards.size == 10 })
        assertEquals(40, started.players.sumOf { it.informationCards.size })
        assertEquals(84, started.sharePriceDrawPile.size)
        assertEquals(0, started.sharePriceDiscardPile.size)
        assertEquals(124, (
            started.players.flatMap { it.informationCards }.map { it.cardId } +
                started.sharePriceDrawPile.map { it.cardId }
            ).distinct().size)
        started.players.forEach { player ->
            assertTrue(player.informationCards.all { it.ownerId == player.id })
        }
    }

    @Test
    fun `ten player game deals one hundred cards from the expanded inventory`() {
        val started = GameEngine.startGame(
            setup(10),
            MarketCardDecks.sharePriceCardInstances(10).shuffled()
        )
        assertTrue(started.players.all { it.informationCards.size == 10 })
        assertEquals(100, started.players.sumOf { it.informationCards.size })
        assertEquals(148, started.sharePriceDrawPile.size)
        assertEquals(248, (
            started.players.flatMap { it.informationCards }.map { it.cardId } +
                started.sharePriceDrawPile.map { it.cardId }
            ).distinct().size)
    }


    @Test
    fun `player view exposes only the requesting player's private information`() {
        val namedSetup = setup(3).copy(players = setup(3).players.mapIndexed { index, player ->
            player.copy(displayName = listOf("Aarav", "Mira", "Dev")[index])
        })
        val state = GameEngine.startGame(namedSetup)
        val viewer = GameEngine.viewForPlayer(state, PlayerId("p2"))

        assertEquals(PlayerId("p2"), viewer.viewerId)
        assertEquals(listOf(PlayerId("p1"), PlayerId("p2"), PlayerId("p3")), viewer.players.map { it.id })
        assertEquals(listOf("Aarav", "Mira", "Dev"), viewer.players.map { it.displayName })
        assertTrue(viewer.players.all { it.holdings == Company.entries.associateWith { 0 } })
        assertEquals(10, viewer.ownInformationCards.size)
        assertTrue(viewer.ownInformationCards.all { it.ownerId == PlayerId("p2") })
        assertEquals(700, viewer.ownPortfolio.cash)
        assertEquals(Company.entries.associateWith { 0 }, viewer.ownPortfolio.holdings)
        assertEquals(emptyList(), viewer.ownTransactionHistory)
    }


    @Test
    fun `player view filters personal transaction history by viewer`() {
        val initial = GameEngine.startGame(setup(3))
        val afterBuy = (GameEngine.apply(initial, GameCommand.Buy(Company.IDEA, 2))
            as CommandResult.Accepted).state

        val buyerView = GameEngine.viewForPlayer(afterBuy, PlayerId("p1"))
        val otherView = GameEngine.viewForPlayer(afterBuy, PlayerId("p2"))
        assertEquals(1, buyerView.ownTransactionHistory.size)
        assertEquals(PlayerId("p1"), buyerView.ownTransactionHistory.single().playerId)
        assertTrue(otherView.ownTransactionHistory.isEmpty())
        assertTrue(otherView.ownInformationCards.all { it.ownerId == PlayerId("p2") })
        assertEquals(2, buyerView.players.first { it.id == PlayerId("p1") }.sharesIn(Company.IDEA))
        assertEquals(0, otherView.players.first { it.id == PlayerId("p1") }.sharesIn(Company.KOTAK_BANK))
        assertEquals(0, otherView.players.first { it.id == PlayerId("p2") }.sharesIn(Company.IDEA))
        assertEquals(700, otherView.ownPortfolio.cash)
    }

    @Test
    fun `player view rejects a viewer outside the game`() {
        val state = GameEngine.startGame(setup())
        assertFailsWith<IllegalArgumentException> {
            GameEngine.viewForPlayer(state, PlayerId("outsider"))
        }
    }

    @Test
    fun `start rejects missing duplicate or altered physical deck inventory`() {
        val deck = MarketCardDecks.sharePriceCardInstances(2)
        assertFailsWith<IllegalArgumentException> { GameEngine.startGame(setup(), deck.drop(1)) }
        assertFailsWith<IllegalArgumentException> {
            GameEngine.startGame(setup(), deck.dropLast(1) + deck.first())
        }
        assertFailsWith<IllegalArgumentException> {
            GameEngine.startGame(setup(), deck.mapIndexed { index, card ->
                if (index == 0) card.copy(cardId = deck[1].cardId) else card
            })
        }
    }

    @Test
    fun `settlement reveals and discards each dealt card exactly once`() {
        var state = GameEngine.startGame(setup())
        state = state.copy(phase = GamePhase.SETTLEMENT, round = 3)
        val revealed = state.players.flatMap { it.informationCards }
        val reviewed = GameEngine.beginSettlementCardReview(state)
        assertEquals(revealed.map { it.cardId }.toSet(),
            reviewed.settlementCardReview!!.revealedCards.map { it.cardId }.toSet())
        assertTrue(reviewed.players.all { it.informationCards.isEmpty() })
        assertEquals(20, reviewed.sharePriceDiscardPile.size)
        assertEquals(104, reviewed.sharePriceDrawPile.size)
    }

    @Test
    fun `next period redeals ten cards and recycles discarded cards`() {
        val state = fullySettled(GameEngine.startGame(setup(3)))
        val recycled = GameEngine.sharePriceCardsAvailableForNextPeriod(state)
        val next = GameEngine.beginNextBargainPeriod(state, recycled.reversed())

        assertEquals(2, next.bargainPeriod)
        assertTrue(next.players.all { it.informationCards.size == 10 })
        assertEquals(94, next.sharePriceDrawPile.size)
        assertTrue(next.sharePriceDiscardPile.isEmpty())
        assertEquals(124, (
            next.players.flatMap { it.informationCards }.map { it.cardId } +
                next.sharePriceDrawPile.map { it.cardId }
            ).distinct().size)
    }


    @Test
    fun `next period rejects altered physical card contents`() {
        val state = fullySettled(GameEngine.startGame(setup()))
        val available = GameEngine.sharePriceCardsAvailableForNextPeriod(state)
        val altered = available.toMutableList()
        val original = altered.first()
        altered[0] = original.copy(card = original.card.copy(movement = -original.card.movement))
        assertFailsWith<IllegalArgumentException> {
            GameEngine.beginNextBargainPeriod(state, altered)
        }
    }

    @Test
    fun `next period rejects a deck that omits or duplicates a physical card`() {
        val state = fullySettled(GameEngine.startGame(setup()))
        val available = GameEngine.sharePriceCardsAvailableForNextPeriod(state)
        assertFailsWith<IllegalArgumentException> {
            GameEngine.beginNextBargainPeriod(state, available.drop(1))
        }
        assertFailsWith<IllegalArgumentException> {
            GameEngine.beginNextBargainPeriod(state, available.dropLast(1) + available.first())
        }
    }
}
