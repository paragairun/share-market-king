package in.sharemarketking.game

enum class CurrencyCard(val percentage: Int) {
    POSITIVE_TEN(10),
    NEGATIVE_TEN(-10)
}

data class SharePriceCard(
    val company: Company,
    val movement: Int
) {
    init {
        require(movement != 0) { "A share-price card must move the price." }
        require(kotlin.math.abs(movement) in company.movementMagnitudes) {
            "Movement must be one of the approved magnitudes for the company."
        }
    }
}

/**
 * Creates the approved physical card inventories. The returned lists are
 * unshuffled; the game/session layer owns randomization and draw order.
 */
object MarketCardDecks {
    fun sharePriceCards(playerCount: Int): List<SharePriceCard> {
        require(playerCount in 2..10) { "A game requires 2 to 10 players." }
        val copies = if (playerCount <= 6) 2 else 4
        return buildList {
            Company.entries.forEach { company ->
                company.movementMagnitudes.forEach { magnitude ->
                    add(SharePriceCard(company, magnitude))
                    add(SharePriceCard(company, -magnitude))
                }
            }
        }.flatMap { card -> List(copies) { card } }
    }

    fun currencyCards(playerCount: Int): List<CurrencyCard> {
        require(playerCount in 2..10) { "A game requires 2 to 10 players." }
        val copiesPerType = if (playerCount <= 6) 4 else 8
        return CurrencyCard.entries.flatMap { card -> List(copiesPerType) { card } }
    }

    fun specialCards(playerCount: Int): List<SpecialCardType> {
        require(playerCount in 2..10) { "A game requires 2 to 10 players." }
        val copiesPerType = if (playerCount <= 6) 2 else 4
        return SpecialCardType.entries.flatMap { type -> List(copiesPerType) { type } }
    }
}
