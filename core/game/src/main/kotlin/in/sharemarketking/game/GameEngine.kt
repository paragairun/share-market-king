package in.sharemarketking.game

/** Pure, deterministic rules shared by offline, AI and online play. */
object GameEngine {

    fun startGame(state: GameState): GameState {
        require(state.phase == GamePhase.SETUP) { "Only a game in setup can be started." }
        return state.copy(
            phase = GamePhase.BARGAINING,
            round = 1,
            activePlayerIndex = state.startingPlayerIndex,
            transactionsRemainingByPlayer = state.players.associate { it.id to 1 }
        )
    }

    fun apply(state: GameState, command: GameCommand): CommandResult {
        if (state.phase != GamePhase.BARGAINING) {
            return CommandResult.Rejected(RejectionReason.GAME_NOT_BARGAINING)
        }

        val player = state.players[state.activePlayerIndex]
        if ((state.transactionsRemainingByPlayer[player.id] ?: 0) <= 0) {
            return CommandResult.Rejected(RejectionReason.NO_TRANSACTION_REMAINING)
        }

        val changedPlayers = state.players.toMutableList()
        val nextId = (state.transactionHistory.lastOrNull()?.id ?: 0L) + 1L
        val record: TransactionRecord

        when (command) {
            is GameCommand.Buy -> {
                if (command.quantity <= 0) return rejected(RejectionReason.INVALID_QUANTITY)
                val marketState = state.market[command.company]
                    ?: return rejected(RejectionReason.COMPANY_INSOLVENT)
                if (marketState.isInsolvent) return rejected(RejectionReason.COMPANY_INSOLVENT)
                val newHolding = player.sharesIn(command.company) + command.quantity
                if (newHolding > Company.MAX_SHARES_PER_PLAYER_PER_COMPANY) {
                    return rejected(RejectionReason.INVALID_QUANTITY)
                }
                val totalCost = marketState.price * command.quantity
                if (totalCost > player.cash) return rejected(RejectionReason.INSUFFICIENT_CASH)
                changedPlayers[state.activePlayerIndex] = player.copy(
                    cash = player.cash - totalCost,
                    holdings = player.holdings + (command.company to newHolding)
                )
                record = TransactionRecord(nextId, state.bargainPeriod, state.round, player.id,
                    TransactionType.BUY, command.company, command.quantity, marketState.price, -totalCost)
            }

            is GameCommand.Sell -> {
                if (command.quantity <= 0) return rejected(RejectionReason.INVALID_QUANTITY)
                val marketState = state.market[command.company]
                    ?: return rejected(RejectionReason.COMPANY_INSOLVENT)
                if (marketState.isInsolvent) return rejected(RejectionReason.COMPANY_INSOLVENT)
                val currentHolding = player.sharesIn(command.company)
                if (command.quantity > currentHolding) return rejected(RejectionReason.INSUFFICIENT_SHARES)
                val proceeds = marketState.price * command.quantity
                changedPlayers[state.activePlayerIndex] = player.copy(
                    cash = player.cash + proceeds,
                    holdings = player.holdings + (command.company to currentHolding - command.quantity)
                )
                record = TransactionRecord(nextId, state.bargainPeriod, state.round, player.id,
                    TransactionType.SELL, command.company, command.quantity, marketState.price, proceeds)
            }

            GameCommand.PlayLoanStockMatured -> {
                if (player.cardsOf(SpecialCardType.LOAN_STOCK_MATURED) <= 0) {
                    return rejected(RejectionReason.SPECIAL_CARD_NOT_HELD)
                }
                changedPlayers[state.activePlayerIndex] = player.copy(
                    cash = player.cash + Company.LOAN_STOCK_MATURED_CREDIT,
                    specialCards = consumeCard(player, SpecialCardType.LOAN_STOCK_MATURED)
                )
                record = TransactionRecord(nextId, state.bargainPeriod, state.round, player.id,
                    TransactionType.LOAN_STOCK_MATURED, null, 0, 0, Company.LOAN_STOCK_MATURED_CREDIT)
            }

            is GameCommand.RedeemDebenture -> {
                if (player.cardsOf(SpecialCardType.DEBENTURE) <= 0) {
                    return rejected(RejectionReason.SPECIAL_CARD_NOT_HELD)
                }
                val marketState = state.market[command.company]
                    ?: return rejected(RejectionReason.COMPANY_INSOLVENT)
                if (!marketState.isInsolvent) return rejected(RejectionReason.NO_INSOLVENT_SHARES_FOR_DEBENTURE)
                val quantity = player.sharesIn(command.company)
                if (quantity <= 0) return rejected(RejectionReason.NO_INSOLVENT_SHARES_FOR_DEBENTURE)
                val redemption = quantity * command.company.openingPrice
                changedPlayers[state.activePlayerIndex] = player.copy(
                    cash = player.cash + redemption,
                    holdings = player.holdings + (command.company to 0),
                    specialCards = consumeCard(player, SpecialCardType.DEBENTURE)
                )
                record = TransactionRecord(nextId, state.bargainPeriod, state.round, player.id,
                    TransactionType.DEBENTURE, command.company, quantity, command.company.openingPrice, redemption)
            }

            GameCommand.Pass -> {
                record = TransactionRecord(nextId, state.bargainPeriod, state.round, player.id,
                    TransactionType.PASS, null, 0, 0, 0)
            }
        }

        val updated = state.copy(transactionHistory = state.transactionHistory + record)
        return CommandResult.Accepted(advanceAfterTransaction(updated, changedPlayers))
    }

    private fun consumeCard(player: PlayerState, type: SpecialCardType): Map<SpecialCardType, Int> {
        val remaining = player.cardsOf(type) - 1
        return if (remaining == 0) player.specialCards - type
        else player.specialCards + (type to remaining)
    }

    private fun rejected(reason: RejectionReason) = CommandResult.Rejected(reason)

    private fun advanceAfterTransaction(state: GameState, players: List<PlayerState>): GameState {
        val currentPlayer = state.players[state.activePlayerIndex]
        val remaining = state.transactionsRemainingByPlayer.toMutableMap()
        remaining[currentPlayer.id] = (remaining[currentPlayer.id] ?: 0) - 1

        val nextPlayerIndex = (state.activePlayerIndex + 1) % state.players.size
        val nextPlayer = players[nextPlayerIndex]
        if ((remaining[nextPlayer.id] ?: 0) > 0) {
            return state.copy(players = players, activePlayerIndex = nextPlayerIndex,
                transactionsRemainingByPlayer = remaining)
        }

        if (remaining.values.all { it == 0 }) {
            if (state.round < 3) {
                return state.copy(players = players, round = state.round + 1,
                    activePlayerIndex = state.startingPlayerIndex,
                    transactionsRemainingByPlayer = players.associate { it.id to 1 })
            }
            return state.copy(players = players, phase = GamePhase.SETTLEMENT,
                transactionsRemainingByPlayer = remaining)
        }

        return state.copy(players = players, activePlayerIndex = nextPlayerIndex,
            transactionsRemainingByPlayer = remaining)
    }
}
