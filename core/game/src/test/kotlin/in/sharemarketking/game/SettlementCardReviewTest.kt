package sharemarketking.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SettlementCardReviewTest {
    private fun state(): GameState {
        val players = listOf(
            PlayerState(PlayerId("chair"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 110 else 0 }),
            PlayerState(PlayerId("director"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 80 else 0 }),
            PlayerState(PlayerId("other"))
        )
        val started = GameEngine.startGame(GameState(players = players))
        return started.copy(
            players = started.players.map { it.copy(informationCards = emptyList()) },
            phase = GamePhase.SETTLEMENT,
            round = 3
        )
    }

    private fun card(id: String, owner: String, movement: Int) = OwnedSharePriceCard(
        id,
        SharePriceCard(Company.IDEA, Company.IDEA.movementMagnitudes.indexOf(kotlin.math.abs(movement)), movement),
        PlayerId(owner)
    )

    @Test
    fun `Director may remove own revealed card and Chairman may override with any card`() {
        var state = GameEngine.beginSettlementCardReview(state(), listOf(
            card("d-own", "director", -5),
            card("p-other", "other", 5),
            card("c-own", "chair", 10)
        ))
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state,
            GameCommand.ResolveCompanyCardReview(Company.IDEA, "d-own", "p-other")
        )).state
        assertEquals(listOf("d-own", "p-other", "c-own"), GameEngine.cardsForCompanyReview(state, Company.IDEA).map { it.cardId }.let { ids -> ids })
        assertEquals("p-other", state.settlementCardReview?.removals?.get(Company.IDEA)?.cardId)
        assertEquals(true, state.settlementCardReview?.removals?.get(Company.IDEA)?.chairmanOverride)
    }

    @Test
    fun `Director cannot remove another player's card and company review can only complete once`() {
        val state = GameEngine.beginSettlementCardReview(state(), listOf(
            card("d-own", "director", -5),
            card("p-other", "other", 5)
        ))
        val rejected = assertIs<CommandResult.Rejected>(GameEngine.apply(state,
            GameCommand.ResolveCompanyCardReview(Company.IDEA, "p-other", null)
        ))
        assertEquals(RejectionReason.INVALID_CARD_REMOVAL, rejected.reason)
        val accepted = assertIs<CommandResult.Accepted>(GameEngine.apply(state,
            GameCommand.ResolveCompanyCardReview(Company.IDEA, "d-own", null)
        )).state
        val duplicate = assertIs<CommandResult.Rejected>(GameEngine.apply(accepted,
            GameCommand.ResolveCompanyCardReview(Company.IDEA, null, null)
        ))
        assertEquals(RejectionReason.SETTLEMENT_REVIEW_ALREADY_RESOLVED, duplicate.reason)
    }

    @Test
    fun `reviewed net movements exclude exactly the final removed card`() {
        var state = GameEngine.beginSettlementCardReview(state(), listOf(
            card("d-own", "director", -5),
            card("p-other", "other", 10)
        ))
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state,
            GameCommand.ResolveCompanyCardReview(Company.IDEA, "d-own", "d-own")
        )).state
        Company.entries.filter { it != Company.IDEA }.forEach { company ->
            state = assertIs<CommandResult.Accepted>(GameEngine.apply(state,
                GameCommand.ResolveCompanyCardReview(company, null, null)
            )).state
        }
        assertEquals(10, GameEngine.reviewedNetMovements(state).getValue(Company.IDEA))
        val settled = GameEngine.applyReviewedSharePriceMovements(state)
        assertEquals(20, settled.market.getValue(Company.IDEA).price)
    }
}
