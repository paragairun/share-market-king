package in.sharemarketking.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class GameEngineTest {
    private fun game(): GameState = GameState(
        players = listOf(PlayerState(PlayerId("p1")), PlayerState(PlayerId("p2")))
    ).let(GameEngine::startGame)

    private fun reviewAndApplyPriceMovements(state: GameState): GameState {
        var reviewed = state.copy(
            phase = GamePhase.SETTLEMENT,
            round = 3,
            settlementCardReview = null
        )
        reviewed = GameEngine.beginSettlementCardReview(reviewed)
        Company.entries.forEach { company ->
            reviewed = (GameEngine.apply(
                reviewed,
                GameCommand.ResolveCompanyCardReview(company, null, null)
            ) as CommandResult.Accepted).state
        }
        return GameEngine.applyReviewedSharePriceMovements(reviewed)
    }

    private fun reviewAndResolveCurrency(state: GameState): GameState =
        GameEngine.applyCurrencyCards(reviewAndApplyPriceMovements(state), emptyList())

    private fun finishSettlement(state: GameState): GameState =
        GameEngine.recordMarketHistory(GameEngine.completeSpecialSettlementEffects(state))

    @Test
    fun `buy deducts cash and adds shares`() {
        val result = assertIs<CommandResult.Accepted>(GameEngine.apply(game(), GameCommand.Buy(Company.IDEA, 10)))
        assertEquals(400, result.state.players[0].cash)
        assertEquals(10, result.state.players[0].sharesIn(Company.IDEA))
        assertEquals(PlayerId("p2"), result.state.players[result.state.activePlayerIndex].id)
    }

    @Test
    fun `invalid quantity does not consume transaction or create history`() {
        val initial = game()
        val result = assertIs<CommandResult.Rejected>(GameEngine.apply(initial, GameCommand.Buy(Company.IDEA, 0)))
        assertEquals(RejectionReason.INVALID_QUANTITY, result.reason)
        assertEquals(1, initial.transactionsRemainingByPlayer[PlayerId("p1")])
        assertEquals(emptyList(), initial.transactionHistory)
    }

    @Test
    fun `buy cannot exceed approved holding cap`() {
        val initial = game().copy(players = listOf(
            PlayerState(PlayerId("p1"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 199 else 0 }),
            PlayerState(PlayerId("p2"))
        ))
        val result = assertIs<CommandResult.Rejected>(GameEngine.apply(initial, GameCommand.Buy(Company.IDEA, 2)))
        assertEquals(RejectionReason.INVALID_QUANTITY, result.reason)
    }

    @Test
    fun `pass consumes one transaction and advances clockwise`() {
        val result = assertIs<CommandResult.Accepted>(GameEngine.apply(game(), GameCommand.Pass))
        assertEquals(PlayerId("p2"), result.state.players[result.state.activePlayerIndex].id)
        assertEquals(0, result.state.transactionsRemainingByPlayer[PlayerId("p1")])
        assertEquals(TransactionType.PASS, result.state.transactionHistory.single().type)
    }

    @Test
    fun `buy and sell record exact cash impact and ordered IDs`() {
        var state = game()
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Buy(Company.IDEA, 10))).state
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Pass)).state
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Sell(Company.IDEA, 4))).state
        val buy = state.transactionHistory[0]
        val sell = state.transactionHistory[2]
        assertEquals(listOf(1L, 2L, 3L), state.transactionHistory.map { it.id })
        assertEquals(-100, buy.cashDelta)
        assertEquals(40, sell.cashDelta)
        assertEquals(440, state.players[0].cash)
        assertEquals(6, state.players[0].sharesIn(Company.IDEA))
    }

    @Test
    fun `two players receive three transactions before settlement`() {
        var state = game()
        repeat(6) { state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Pass)).state }
        assertEquals(GamePhase.SETTLEMENT, state.phase)
        assertEquals(6, state.transactionHistory.size)
        assertEquals(listOf(1, 1, 1), state.transactionHistory.groupBy { it.playerId }.values.map { it.size }.sorted())
    }

    @Test
    fun `loan stock matured grants one hundred and consumes card and transaction`() {
        val initial = game().copy(players = listOf(
            PlayerState(PlayerId("p1"), specialCards = mapOf(SpecialCardType.LOAN_STOCK_MATURED to 1)),
            PlayerState(PlayerId("p2"))
        ))
        val result = assertIs<CommandResult.Accepted>(GameEngine.apply(initial, GameCommand.PlayLoanStockMatured))
        assertEquals(600, result.state.players[0].cash)
        assertEquals(0, result.state.players[0].cardsOf(SpecialCardType.LOAN_STOCK_MATURED))
        assertEquals(0, result.state.transactionsRemainingByPlayer[PlayerId("p1")])
        val record = result.state.transactionHistory.single()
        assertEquals(TransactionType.LOAN_STOCK_MATURED, record.type)
        assertEquals(100, record.cashDelta)
    }

    @Test
    fun `loan stock matured without card is rejected without consuming transaction`() {
        val initial = game()
        val result = assertIs<CommandResult.Rejected>(GameEngine.apply(initial, GameCommand.PlayLoanStockMatured))
        assertEquals(RejectionReason.SPECIAL_CARD_NOT_HELD, result.reason)
        assertEquals(1, initial.transactionsRemainingByPlayer[PlayerId("p1")])
        assertEquals(emptyList(), initial.transactionHistory)
    }

    @Test
    fun `debenture redeems all shares in chosen insolvent company at opening price`() {
        val initial = game().copy(
            market = Company.entries.associateWith {
                if (it == Company.IDEA) CompanyMarketState(0, isInsolvent = true)
                else CompanyMarketState.initial(it)
            },
            players = listOf(
                PlayerState(PlayerId("p1"), cash = 50,
                    holdings = Company.entries.associateWith { if (it == Company.IDEA) 12 else 0 },
                    specialCards = mapOf(SpecialCardType.DEBENTURE to 1)),
                PlayerState(PlayerId("p2"))
            )
        )
        val result = assertIs<CommandResult.Accepted>(GameEngine.apply(initial, GameCommand.RedeemDebenture(Company.IDEA)))
        assertEquals(170, result.state.players[0].cash)
        assertEquals(0, result.state.players[0].sharesIn(Company.IDEA))
        assertEquals(0, result.state.players[0].cardsOf(SpecialCardType.DEBENTURE))
        val record = result.state.transactionHistory.single()
        assertEquals(TransactionType.DEBENTURE, record.type)
        assertEquals(12, record.quantity)
        assertEquals(10, record.pricePerShare)
        assertEquals(120, record.cashDelta)
    }

    @Test
    fun `debenture cannot redeem solvent company`() {
        val initial = game().copy(players = listOf(
            PlayerState(PlayerId("p1"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 3 else 0 },
                specialCards = mapOf(SpecialCardType.DEBENTURE to 1)),
            PlayerState(PlayerId("p2"))
        ))
        val result = assertIs<CommandResult.Rejected>(GameEngine.apply(initial, GameCommand.RedeemDebenture(Company.IDEA)))
        assertEquals(RejectionReason.NO_INSOLVENT_SHARES_FOR_DEBENTURE, result.reason)
        assertEquals(1, initial.players[0].cardsOf(SpecialCardType.DEBENTURE))
        assertEquals(1, initial.transactionsRemainingByPlayer[PlayerId("p1")])
    }

    @Test
    fun `debenture without card is rejected`() {
        val result = assertIs<CommandResult.Rejected>(GameEngine.apply(game(), GameCommand.RedeemDebenture(Company.IDEA)))
        assertEquals(RejectionReason.SPECIAL_CARD_NOT_HELD, result.reason)
    }

    @Test
    fun `rights issue gives cardholder priority then offers pending players in order`() {
        val initial = GameState(
            players = listOf(
                PlayerState(PlayerId("p1"), cash = 500,
                    holdings = Company.entries.associateWith { if (it == Company.IDEA) 10 else 0 },
                    specialCards = mapOf(SpecialCardType.RIGHTS_ISSUE to 1)),
                PlayerState(PlayerId("p2"), cash = 500,
                    holdings = Company.entries.associateWith { if (it == Company.IDEA) 8 else 0 }),
                PlayerState(PlayerId("p3"), cash = 500,
                    holdings = Company.entries.associateWith { if (it == Company.IDEA) 6 else 0 })
            )
        ).let(GameEngine::startGame)
        var state = assertIs<CommandResult.Accepted>(
            GameEngine.apply(initial, GameCommand.PlayRightsIssue(Company.IDEA, 5))
        ).state
        assertEquals(PlayerId("p2"), state.players[state.activePlayerIndex].id)
        assertEquals(15, state.players[0].sharesIn(Company.IDEA))
        assertEquals(450, state.players[0].cash)
        assertEquals(0, state.players[0].cardsOf(SpecialCardType.RIGHTS_ISSUE))
        assertEquals(listOf(PlayerId("p2"), PlayerId("p3")), state.pendingRightsIssue?.eligiblePlayerIds)

        state = assertIs<CommandResult.Accepted>(
            GameEngine.apply(state, GameCommand.ResolveRightsIssue(4))
        ).state
        assertEquals(12, state.players[1].sharesIn(Company.IDEA))
        assertEquals(460, state.players[1].cash)
        assertEquals(0, state.transactionsRemainingByPlayer[PlayerId("p2")])

        state = assertIs<CommandResult.Accepted>(
            GameEngine.apply(state, GameCommand.ResolveRightsIssue(null))
        ).state
        assertEquals(1, state.transactionsRemainingByPlayer[PlayerId("p3")])
        assertEquals(6, state.players[2].sharesIn(Company.IDEA))
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Pass)).state
        assertEquals(null, state.pendingRightsIssue)
        assertEquals(2, state.round)
    }

    @Test
    fun `rights issue does not offer players whose turns have already passed`() {
        var state = GameState(
            players = listOf(
                PlayerState(PlayerId("p1"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 8 else 0 }),
                PlayerState(PlayerId("p2"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 10 else 0 },
                    specialCards = mapOf(SpecialCardType.RIGHTS_ISSUE to 1)),
                PlayerState(PlayerId("p3"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 6 else 0 })
            )
        ).let(GameEngine::startGame)
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Pass)).state
        state = assertIs<CommandResult.Accepted>(
            GameEngine.apply(state, GameCommand.PlayRightsIssue(Company.IDEA, 5))
        ).state
        assertEquals(listOf(PlayerId("p3")), state.pendingRightsIssue?.eligiblePlayerIds)
    }


    @Test
    fun `rights issue excludes holders with fewer than two shares`() {
        val initial = GameState(
            players = listOf(
                PlayerState(PlayerId("p1"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 10 else 0 },
                    specialCards = mapOf(SpecialCardType.RIGHTS_ISSUE to 1)),
                PlayerState(PlayerId("p2"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 1 else 0 }),
                PlayerState(PlayerId("p3"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 2 else 0 })
            )
        ).let(GameEngine::startGame)
        val played = assertIs<CommandResult.Accepted>(
            GameEngine.apply(initial, GameCommand.PlayRightsIssue(Company.IDEA, 5))
        ).state
        assertEquals(listOf(PlayerId("p3")), played.pendingRightsIssue?.eligiblePlayerIds)
    }

    @Test
    fun `Rights Issue cannot buy shares in an insolvent company`() {
        val initial = GameState(
            players = listOf(
                PlayerState(PlayerId("p1"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 10 else 0 },
                    specialCards = mapOf(SpecialCardType.RIGHTS_ISSUE to 1)),
                PlayerState(PlayerId("p2"))
            ),
            market = Company.entries.associateWith {
                if (it == Company.IDEA) CompanyMarketState(0, isInsolvent = true)
                else CompanyMarketState.initial(it)
            }
        ).let(GameEngine::startGame)
        val rejected = assertIs<CommandResult.Rejected>(
            GameEngine.apply(initial, GameCommand.PlayRightsIssue(Company.IDEA, 5))
        )
        assertEquals(RejectionReason.COMPANY_INSOLVENT, rejected.reason)
        assertEquals(1, initial.transactionsRemainingByPlayer[PlayerId("p1")])
        assertEquals(1, initial.players[0].cardsOf(SpecialCardType.RIGHTS_ISSUE))
    }


    @Test
    fun `unresolved Rights Issue offer cannot be overwritten by another card`() {
        val initial = GameState(
            players = listOf(
                PlayerState(PlayerId("p1"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 10 else 0 },
                    specialCards = mapOf(SpecialCardType.RIGHTS_ISSUE to 1)),
                PlayerState(PlayerId("p2"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 8 else 0 },
                    specialCards = mapOf(SpecialCardType.RIGHTS_ISSUE to 1)),
                PlayerState(PlayerId("p3"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 6 else 0 })
            )
        ).let(GameEngine::startGame)
        val firstIssue = (GameEngine.apply(initial, GameCommand.PlayRightsIssue(Company.IDEA, 5))
            as CommandResult.Accepted).state
        val declined = (GameEngine.apply(firstIssue, GameCommand.ResolveRightsIssue(null))
            as CommandResult.Accepted).state
        val secondIssue = GameEngine.apply(declined, GameCommand.PlayRightsIssue(Company.IDEA, 4))
        assertEquals(RejectionReason.RIGHTS_ISSUE_ALREADY_PENDING,
            (secondIssue as CommandResult.Rejected).reason)
        assertEquals(listOf(PlayerId("p2"), PlayerId("p3")), declined.pendingRightsIssue?.eligiblePlayerIds)
    }

    @Test
    fun `rights issue offer must be resolved before regular transaction`() {
        val initial = GameState(
            players = listOf(
                PlayerState(PlayerId("p1"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 10 else 0 },
                    specialCards = mapOf(SpecialCardType.RIGHTS_ISSUE to 1)),
                PlayerState(PlayerId("p2"), holdings = Company.entries.associateWith { if (it == Company.IDEA) 8 else 0 }),
                PlayerState(PlayerId("p3"))
            )
        ).let(GameEngine::startGame)
        val afterPlay = assertIs<CommandResult.Accepted>(
            GameEngine.apply(initial, GameCommand.PlayRightsIssue(Company.IDEA, 5))
        ).state
        val rejected = assertIs<CommandResult.Rejected>(
            GameEngine.apply(afterPlay, GameCommand.Pass)
        )
        assertEquals(RejectionReason.RIGHTS_ISSUE_RESPONSE_REQUIRED, rejected.reason)
        assertEquals(1, afterPlay.transactionsRemainingByPlayer[PlayerId("p2")])
    }


    @Test
    fun `Share Suspended freezes solvent company at its previous closing price next period`() {
        var state = reviewAndResolveCurrency(game().copy(
            bargainPeriod = 1,
            market = Company.entries.associateWith {
                if (it == Company.IDEA) CompanyMarketState(35, latestMovement = 5)
                else CompanyMarketState.initial(it)
            },
            players = game().players.mapIndexed { index, player ->
                if (index == 0) player.copy(specialCards = mapOf(SpecialCardType.SHARE_SUSPENDED to 1))
                else player
            }
        ))
        val played = assertIs<CommandResult.Accepted>(
            GameEngine.apply(state, GameCommand.PlayShareSuspended(PlayerId("p1"), Company.IDEA))
        ).state
        assertEquals(0, played.players[0].cardsOf(SpecialCardType.SHARE_SUSPENDED))
        assertEquals(35, played.market.getValue(Company.IDEA).price)
        assertEquals(2, played.market.getValue(Company.IDEA).suspendedForPeriod)
        val finished = finishSettlement(played)
        state = GameEngine.beginNextBargainPeriod(finished, GameEngine.sharePriceCardsAvailableForNextPeriod(finished).reversed())
        assertEquals(2, state.bargainPeriod)
        assertEquals(35, state.market.getValue(Company.IDEA).price)
        assertEquals(2, state.market.getValue(Company.IDEA).suspendedForPeriod)
        assertEquals(GamePhase.BARGAINING, state.phase)
    }

    @Test
    fun `Share Suspended restores insolvent company to opening price for next period`() {
        val initial = GameEngine.startGame(GameState(
            players = listOf(
                PlayerState(PlayerId("p1"), specialCards = mapOf(SpecialCardType.SHARE_SUSPENDED to 1)),
                PlayerState(PlayerId("p2"))
            ),
            market = Company.entries.associateWith {
                if (it == Company.IDEA) CompanyMarketState(0, isInsolvent = true)
                else CompanyMarketState.initial(it)
            }
        )).copy(phase = GamePhase.SETTLEMENT)
        val ready = reviewAndResolveCurrency(initial)
        val played = assertIs<CommandResult.Accepted>(
            GameEngine.apply(ready, GameCommand.PlayShareSuspended(PlayerId("p1"), Company.IDEA))
        ).state
        assertEquals(Company.IDEA.openingPrice, played.market.getValue(Company.IDEA).price)
        assertEquals(false, played.market.getValue(Company.IDEA).isInsolvent)
        assertEquals(Company.IDEA.openingPrice, played.market.getValue(Company.IDEA).latestMovement)
        val finished = finishSettlement(played)
        val next = GameEngine.beginNextBargainPeriod(finished, GameEngine.sharePriceCardsAvailableForNextPeriod(finished).reversed())
        assertEquals(Company.IDEA.openingPrice, next.market.getValue(Company.IDEA).price)
        assertEquals(2, next.market.getValue(Company.IDEA).suspendedForPeriod)
    }

    @Test
    fun `Share Suspended cannot be played before settlement and cannot suspend same company twice`() {
        val inPlay = game().copy(players = listOf(
            PlayerState(PlayerId("p1"), specialCards = mapOf(SpecialCardType.SHARE_SUSPENDED to 1)),
            PlayerState(PlayerId("p2"))
        ))
        val tooEarly = assertIs<CommandResult.Rejected>(
            GameEngine.apply(inPlay, GameCommand.PlayShareSuspended(PlayerId("p1"), Company.IDEA))
        )
        assertEquals(RejectionReason.SHARE_SUSPENDED_ONLY_AFTER_TRANSACTIONS, tooEarly.reason)

        val settlement = reviewAndResolveCurrency(inPlay.copy(phase = GamePhase.SETTLEMENT, round = 3))
        val first = assertIs<CommandResult.Accepted>(
            GameEngine.apply(settlement, GameCommand.PlayShareSuspended(PlayerId("p1"), Company.IDEA))
        ).state
        val second = assertIs<CommandResult.Rejected>(
            GameEngine.apply(first, GameCommand.PlayShareSuspended(PlayerId("p1"), Company.IDEA))
        )
        assertEquals(RejectionReason.COMPANY_ALREADY_SUSPENDED, second.reason)
    }

    @Test
    fun `currency cards apply net direction to cash and round to nearest five`() {
        val settlement = game().copy(phase = GamePhase.SETTLEMENT, players = listOf(
            PlayerState(PlayerId("p1"), cash = 525), PlayerState(PlayerId("p2"), cash = 470)
        ))
        val ready = reviewAndApplyPriceMovements(settlement)
        val positive = GameEngine.applyCurrencyCards(ready, listOf(
            CurrencyCard.POSITIVE_TEN, CurrencyCard.POSITIVE_TEN, CurrencyCard.NEGATIVE_TEN
        ))
        assertEquals(580, positive.players[0].cash)
        assertEquals(515, positive.players[1].cash)
        assertEquals(true, positive.currencyCardsResolved)
    }

    @Test
    fun `currency cards with negative net reduce cash and zero net changes nothing`() {
        val settlement = game().copy(phase = GamePhase.SETTLEMENT, players = listOf(
            PlayerState(PlayerId("p1"), cash = 525), PlayerState(PlayerId("p2"), cash = 500)
        ))
        val ready = reviewAndApplyPriceMovements(settlement)
        val negative = GameEngine.applyCurrencyCards(ready, listOf(
            CurrencyCard.NEGATIVE_TEN, CurrencyCard.NEGATIVE_TEN, CurrencyCard.POSITIVE_TEN
        ))
        assertEquals(470, negative.players[0].cash)
        assertEquals(450, negative.players[1].cash)
        val zero = GameEngine.applyCurrencyCards(ready, listOf(CurrencyCard.POSITIVE_TEN, CurrencyCard.NEGATIVE_TEN))
        assertEquals(525, zero.players[0].cash)
        assertEquals(500, zero.players[1].cash)
        assertEquals(true, zero.currencyCardsResolved)
    }

    @Test
    fun `currency cards can only resolve once and only during settlement`() {
        val settlement = game().copy(phase = GamePhase.SETTLEMENT)
        val ready = reviewAndApplyPriceMovements(settlement)
        val resolved = GameEngine.applyCurrencyCards(ready, listOf(CurrencyCard.POSITIVE_TEN))
        kotlin.test.assertFailsWith<IllegalArgumentException> { GameEngine.applyCurrencyCards(resolved, listOf(CurrencyCard.POSITIVE_TEN)) }
        kotlin.test.assertFailsWith<IllegalArgumentException> { GameEngine.applyCurrencyCards(game(), emptyList()) }
    }

    @Test
    fun `settlement stages cannot be skipped or reordered`() {
        val settlement = game().copy(phase = GamePhase.SETTLEMENT, round = 3)
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            GameEngine.applyCurrencyCards(settlement, emptyList())
        }
        val bypassedReview = GameEngine.applySharePriceMovements(settlement, emptyMap())
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            GameEngine.applyCurrencyCards(bypassedReview, emptyList())
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            GameEngine.recordMarketHistory(reviewAndResolveCurrency(settlement))
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            GameEngine.beginNextBargainPeriod(
                settlement,
                GameEngine.sharePriceCardsAvailableForNextPeriod(settlement).reversed()
            )
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            GameEngine.completeSpecialSettlementEffects(reviewAndApplyPriceMovements(settlement))
        }
        val currencyResolved = reviewAndResolveCurrency(settlement)
        val effectsCompleted = GameEngine.completeSpecialSettlementEffects(currencyResolved)
        val recorded = GameEngine.recordMarketHistory(effectsCompleted)
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            GameEngine.completeSpecialSettlementEffects(effectsCompleted)
        }
        assertEquals(1, recorded.marketHistory.size)
    }

    @Test
    fun `Share Suspended cannot be played before currency settlement stage`() {
        val initial = GameEngine.startGame(GameState(players = listOf(
            PlayerState(PlayerId("p1"), specialCards = mapOf(SpecialCardType.SHARE_SUSPENDED to 1)),
            PlayerState(PlayerId("p2"))
        ))).copy(phase = GamePhase.SETTLEMENT, round = 3)
        val notReady = assertIs<CommandResult.Rejected>(
            GameEngine.apply(initial, GameCommand.PlayShareSuspended(PlayerId("p1"), Company.IDEA))
        )
        assertEquals(RejectionReason.SHARE_SUSPENDED_ONLY_AFTER_TRANSACTIONS, notReady.reason)
    }


    @Test
    fun `final game completes only after final settlement is recorded`() {
        val notFinal = finishSettlement(reviewAndResolveCurrency(game().copy(
            phase = GamePhase.SETTLEMENT,
            bargainPeriod = 1,
            configuredBargainPeriods = 3
        )))
        kotlin.test.assertFailsWith<IllegalArgumentException> { GameEngine.completeGame(notFinal) }

        val finalPeriod = finishSettlement(reviewAndResolveCurrency(game().copy(
            phase = GamePhase.SETTLEMENT,
            bargainPeriod = 3,
            configuredBargainPeriods = 3
        )))
        assertEquals(GamePhase.COMPLETED, GameEngine.completeGame(finalPeriod).phase)
    }

    @Test
    fun `next Bargain Period rotates starting player clockwise`() {
        val settled = finishSettlement(reviewAndResolveCurrency(game().copy(phase = GamePhase.SETTLEMENT, bargainPeriod = 1)))
        val next = GameEngine.beginNextBargainPeriod(settled, GameEngine.sharePriceCardsAvailableForNextPeriod(settled).reversed())
        assertEquals(1, next.startingPlayerIndex)
        assertEquals(1, next.activePlayerIndex)
        assertEquals(1, next.round)
        assertEquals(1, next.transactionsRemainingByPlayer[PlayerId("p1")])
        assertEquals(null, next.settlementCardReview)
        assertEquals(false, next.sharePriceMovementsResolved)
        assertEquals(false, next.reviewedSharePriceMovementsApplied)
        assertEquals(false, next.currencyCardsResolved)
        assertEquals(false, next.specialSettlementEffectsResolved)
    }


    @Test
    fun `suspended company accepts normal share price movement at period settlement`() {
        val suspended = game().copy(
            phase = GamePhase.SETTLEMENT,
            market = Company.entries.associateWith {
                if (it == Company.IDEA) CompanyMarketState(35, suspendedForPeriod = 1)
                else CompanyMarketState.initial(it)
            }
        )
        val settled = GameEngine.applySharePriceMovements(suspended, mapOf(Company.IDEA to -10))
        assertEquals(25, settled.market.getValue(Company.IDEA).price)
        assertEquals(-10, settled.market.getValue(Company.IDEA).latestMovement)
        assertEquals(null, settled.market.getValue(Company.IDEA).suspendedForPeriod)
    }

    @Test
    fun `positive movement can restore an insolvent company and negative movement cannot make price negative`() {
        val insolvent = game().copy(
            phase = GamePhase.SETTLEMENT,
            market = Company.entries.associateWith {
                if (it == Company.IDEA) CompanyMarketState(0, isInsolvent = true)
                else CompanyMarketState.initial(it)
            }
        )
        val recovered = GameEngine.applySharePriceMovements(insolvent, mapOf(Company.IDEA to 5))
        assertEquals(5, recovered.market.getValue(Company.IDEA).price)
        assertEquals(false, recovered.market.getValue(Company.IDEA).isInsolvent)

        val crashed = GameEngine.applySharePriceMovements(
            game().copy(phase = GamePhase.SETTLEMENT),
            mapOf(Company.RELIANCE to -500)
        )
        assertEquals(0, crashed.market.getValue(Company.RELIANCE).price)
        assertEquals(true, crashed.market.getValue(Company.RELIANCE).isInsolvent)
    }


    @Test
    fun `market history records public prices movements suspension and currency result`() {
        val settlement = game().copy(
            phase = GamePhase.SETTLEMENT,
            round = 3,
            settlementCardReview = SettlementCardReview(emptyList(), completedCompanies = Company.entries.toSet()),
            currencyCardsResolved = true,
            sharePriceMovementsResolved = true,
            reviewedSharePriceMovementsApplied = true,
            specialSettlementEffectsResolved = true,
            currencyCardNetPercentage = 10,
            players = listOf(PlayerState(PlayerId("p1"), cash = 550), PlayerState(PlayerId("p2"), cash = 450)),
            market = Company.entries.associateWith { company ->
                when (company) {
                    Company.IDEA -> CompanyMarketState(15, latestMovement = 5, suspendedForPeriod = 2)
                    Company.KOTAK_BANK -> CompanyMarketState(0, isInsolvent = true, latestMovement = -25)
                    else -> CompanyMarketState.initial(company)
                }
            }
        )
        val recorded = GameEngine.recordMarketHistory(settlement)
        val entry = recorded.marketHistory.single()
        assertEquals(1, entry.bargainPeriod)
        assertEquals(15, entry.companies.getValue(Company.IDEA).price)
        assertEquals(5, entry.companies.getValue(Company.IDEA).movement)
        assertEquals(true, entry.companies.getValue(Company.IDEA).suspendedForNextPeriod)
        assertEquals(true, entry.companies.getValue(Company.KOTAK_BANK).isInsolvent)
        assertEquals(10, entry.currencyCardNetPercentage)
    }

    @Test
    fun `market history requires currency resolution and prevents duplicate period records`() {
        val settlement = game().copy(phase = GamePhase.SETTLEMENT)
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            GameEngine.recordMarketHistory(settlement)
        }
        val resolved = settlement.copy(
            currencyCardsResolved = true, currencyCardNetPercentage = 0,
            sharePriceMovementsResolved = true,
            reviewedSharePriceMovementsApplied = true,
            specialSettlementEffectsResolved = true,
            settlementCardReview = SettlementCardReview(emptyList(), completedCompanies = Company.entries.toSet())
        )
        val recorded = GameEngine.recordMarketHistory(resolved)
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            GameEngine.recordMarketHistory(recorded)
        }
    }
}
