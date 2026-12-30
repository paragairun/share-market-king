package in.sharemarketking.game

sealed interface GameCommand {
    data class Buy(val company: Company, val quantity: Int) : GameCommand
    data class Sell(val company: Company, val quantity: Int) : GameCommand
    data object Pass : GameCommand
}

sealed interface CommandResult {
    data class Accepted(val state: GameState) : CommandResult
    data class Rejected(val reason: RejectionReason) : CommandResult
}

enum class RejectionReason {
    GAME_NOT_BARGAINING,
    NO_TRANSACTION_REMAINING,
    INVALID_QUANTITY,
    COMPANY_INSOLVENT,
    INSUFFICIENT_CASH,
    INSUFFICIENT_SHARES
}
