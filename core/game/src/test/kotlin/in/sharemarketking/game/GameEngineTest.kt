package in.sharemarketking.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class GameEngineTest {
    private fun game(): GameState = GameState(
        players = listOf(PlayerState(PlayerId("p1")), PlayerState(PlayerId("p2")))
    ).let(GameEngine::startGame)

    @Test
    fun `buy deducts cash and adds shares`() {
        val result = assertIs<CommandResult.Accepted>(
            GameEngine.apply(game(), GameCommand.Buy(Company.IDEA, 10))
        )
        assertEquals(400, result.state.players[0].cash)
        assertEquals(10, result.state.players[0].sharesIn(Company.IDEA))
        assertEquals(PlayerId("p2"), result.state.players[result.state.activePlayerIndex].id)
    }

    @Test
    fun `invalid quantity does not consume transaction or change state`() {
        val initial = game()
        val result = assertIs<CommandResult.Rejected>(
            GameEngine.apply(initial, GameCommand.Buy(Company.IDEA, 0))
        )
        assertEquals(RejectionReason.INVALID_QUANTITY, result.reason)
        assertEquals(1, initial.transactionsRemainingByPlayer[PlayerId("p1")])
        assertEquals(emptyList(), initial.transactionHistory)
    }

    @Test
    fun `buy cannot exceed approved company holding cap`() {
        val initial = game().copy(
            players = listOf(
                PlayerState(
                    PlayerId("p1"),
                    cash = 500,
                    holdings = Company.entries.associateWith { if (it == Company.IDEA) 199 else 0 }
                ),
                PlayerState(PlayerId("p2"))
            )
        )
        val result = assertIs<CommandResult.Rejected>(
            GameEngine.apply(initial, GameCommand.Buy(Company.IDEA, 2))
        )
        assertEquals(RejectionReason.INVALID_QUANTITY, result.reason)
    }

    @Test
    fun `pass consumes one transaction and advances clockwise`() {
        val result = assertIs<CommandResult.Accepted>(
            GameEngine.apply(game(), GameCommand.Pass)
        )
        assertEquals(PlayerId("p2"), result.state.players[result.state.activePlayerIndex].id)
        assertEquals(0, result.state.transactionsRemainingByPlayer[PlayerId("p1")])
        assertEquals(TransactionType.PASS, result.state.transactionHistory.single().type)
    }

    @Test
    fun `buy and sell are recorded with exact cash impact and unique ordered IDs`() {
        var state = game()
        state = assertIs<CommandResult.Accepted>(
            GameEngine.apply(state, GameCommand.Buy(Company.IDEA, 10))
        ).state
        state = assertIs<CommandResult.Accepted>(
            GameEngine.apply(state, GameCommand.Pass)
        ).state
        state = assertIs<CommandResult.Accepted>(
            GameEngine.apply(state, GameCommand.Sell(Company.IDEA, 4))
        ).state

        val buy = state.transactionHistory[0]
        val pass = state.transactionHistory[1]
        val sell = state.transactionHistory[2]
        assertEquals(listOf(1L, 2L, 3L), state.transactionHistory.map { it.id })
        assertEquals(TransactionType.BUY, buy.type)
        assertEquals(1, buy.bargainPeriod)
        assertEquals(1, buy.round)
        assertEquals(Company.IDEA, buy.company)
        assertEquals(10, buy.quantity)
        assertEquals(10, buy.pricePerShare)
        assertEquals(-100, buy.cashDelta)
        assertEquals(TransactionType.PASS, pass.type)
        assertEquals(TransactionType.SELL, sell.type)
        assertEquals(40, sell.cashDelta)
        assertEquals(440, state.players[0].cash)
        assertEquals(6, state.players[0].sharesIn(Company.IDEA))
    }

    @Test
    fun `all players receive exactly three transactions before settlement`() {
        var state = game()
        repeat(6) {
            state = assertIs<CommandResult.Accepted>(
                GameEngine.apply(state, GameCommand.Pass)
            ).state
        }
        assertEquals(GamePhase.SETTLEMENT, state.phase)
        assertEquals(3, state.transactionHistory.size)
        assertEquals(listOf(1, 1, 1), state.transactionHistory.groupBy { it.playerId }
            .values.map { it.size }.sorted())
        assertEquals(listOf(1, 1, 2, 2, 3, 3), state.transactionHistory.map { it.round }.sorted())
    }

    @Test
    fun `rejected commands do not create ledger entries`() {
        val initial = game()
        val result = assertIs<CommandResult.Rejected>(
            GameEngine.apply(initial, GameCommand.Buy(Company.RELIANCE, 10))
        )
        assertEquals(RejectionReason.INSUFFICIENT_CASH, result.reason)
        assertEquals(emptyList(), initial.transactionHistory)
    }
}
