package in.sharemarketking.game

import kotlinx.serialization.Serializable

/**
 * The seven companies and opening prices defined by approved Game Specification v2.0.
 * Prices are integer rupees; no floating-point arithmetic is used in the rules engine.
 */
@Serializable
enum class Company(
    val displayName: String,
    val openingPrice: Int,
    val movementMagnitudes: List<Int>
) {
    IDEA("Idea", 10, listOf(5, 5, 10)),
    KOTAK_BANK("Kotak Bank", 25, listOf(5, 10, 10, 15)),
    TATA_MOTORS("Tata Motors", 40, listOf(5, 10, 10, 15)),
    ONGC("ONGC", 50, listOf(5, 10, 15, 20)),
    HAL("HAL", 60, listOf(5, 10, 15, 15, 20)),
    L_AND_T("L&T", 75, listOf(5, 10, 15, 20, 25)),
    RELIANCE("Reliance", 90, listOf(5, 10, 15, 20, 25, 30));

    companion object {
        const val MAX_SHARES_PER_PLAYER_PER_COMPANY: Int = 200
        const val PLAYER_STARTING_CASH: Int = 500
        const val RIGHTS_ISSUE_PRICE: Int = 10
        const val LOAN_STOCK_MATURED_CREDIT: Int = 100
    }
}
