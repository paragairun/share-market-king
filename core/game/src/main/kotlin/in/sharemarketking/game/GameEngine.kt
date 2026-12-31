package in.sharemarketking.game

/**
 * Pure, deterministic game rules. UI, AI and online clients must all submit commands here.
 * This slice implements ordinary transactions and their immutable private-history records.
 */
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
                if (command.quantity <= 0) {
                    return CommandResult.Rejected(RejectionReason.INVALID_QUANTITY)
                }
                val marketState = state.market[command.company]
                    ?: return CommandResult.Rejected(RejectionReason.COMPANY_INSOLVENT)
                if (marketState.isInsolvent) {
                    return CommandResult.Rejected(RejectionReason.COMPANY_INSOLVENT)
                }
                val newHolding = player.sharesIn(command.company) + command.quantity
                if (newHolding > Company.MAX_SHARES_PER_PLAYER_PER_COMPANY) {
                    return CommandResult.Rejected(RejectionReason.INVALID_QUANTITY)
                }
                val totalCost = marketState.price * command.quantity
                if (totalCost > player.cash) {
                    return CommandResult.Rejected(RejectionReason.INSUFFICIENT_CASH)
                }
                changedPlayers[state.activePlayerIndex] = player.copy(
                    cash = player.cash - totalCost,
                    holdings = player.holdings + (command.company to newHolding)
                )
                record = TransactionRecord(
                    id = nextId,
                    bargainPeriod = state.bargainPeriod,
                    round = state.round,
                    playerId = player.id,
                    type = TransactionType.BUY,
                    company = command.company,
                    quantity = command.quantity,
                    pricePerShare = marketState.price,
                    cashDelta = -totalCost
                )
            }

            is GameCommand.Sell -> {
                if (command.quantity <= 0) {
                    return CommandResult.Rejected(RejectionReason.INVALID_QUANTITY)
                }
                val marketState = state.market[command.company]
                    ?: return CommandResult.Rejected(RejectionReason.COMPANY_INSOLVENT)
                if (marketState.isInsolvent) {
                    return CommandResult.Rejected(RejectionReason.COMPANY_INSOLVENT)
                }
                val currentHolding = player.sharesIn(command.company)
                if (command.quantity > currentHolding) {
                    return CommandResult.Rejected(RejectionReason.INSUFFICIENT_SHARES)
                }
                val proceeds = marketState.price * command.quantity
                changedPlayers[state.activePlayerIndex] = player.copy(
                    cash = player.cash + proceeds,
                    holdings = player.holdings + (command.company to currentHolding - command.quantity)
                )
                record = TransactionRecord(
                    id = nextId,
                    bargainPeriod = state.bargainPeriod,
                    round = state.round,
                    playerId = player.id,
                    type = TransactionType.SELL,
                    company = command.company,
                    quantity = command.quantity,
                    pricePerShare = marketState.price,
                    cashDelta = proceeds
                )
            }

            GameCommand.Pass -> {
                record = TransactionRecord(
                    id = nextId,
                    bargainPeriod = state.bargainPeriod,
                    round = state.round,
                    playerId = player.id,
                    type = TransactionType.PASS,
                    company = null,
                    quantity = 0,
                    pricePerShare = 0,
                    cashDelta = 0
                )
            }
        }

        val updated = state.copy(transactionHistory = state.transactionHistory + record)
        return CommandResult.Accepted(advanceAfterTransaction(updated, changedPlayers))
    }

    private fun advanceAfterTransaction(
        state: GameState,
        players: List<PlayerState>
    ): GameState {
        val currentPlayer = state.players[state.activePlayerIndex]
        val remaining = state.transactionsRemainingByPlayer.toMutableMap()
        remaining[currentPlayer.id] = (remaining[currentPlayer.id] ?: 0) - 1

        val nextPlayerIndex = (state.activePlayerIndex + 1) % state.players.size
        val nextPlayer = players[nextPlayerIndex]
        if ((remaining[nextPlayer.id] ?: 0) > 0) {
            return state.copy(
                players = players,
                activePlayerIndex = nextPlayerIndex,
                transactionsRemainingByPlayer = remaining
            )
        }

        val roundComplete = remaining.values.all { it == 0 }
        if (!roundComplete) {
            return state.copy(
                players = players,
                activePlayerIndex = nextPlayerIndex,
                transactionsRemainingByPlayer = remaining
            )
        }

        if (state.round < 3) {
            return state.copy(
                players = players,
                round = state.round + 1,
                activePlayerIndex = state.startingPlayerIndex,
                transactionsRemainingByPlayer = players.associate { it.id to 1 }
            )
        }

        return state.copy(
            players = players,
            phase = GamePhase.SETTLEMENT,
            transactionsRemainingByPlayer = remaining
        )
    }
}
