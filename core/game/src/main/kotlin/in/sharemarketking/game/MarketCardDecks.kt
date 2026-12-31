package sharemarketking.game

import kotlinx.serialization.Serializable

@Serializable
enum class CurrencyCard(val percentage: Int) {
    POSITIVE_TEN(10),
    NEGATIVE_TEN(-10)
}

@Serializable
data class SharePriceCard(
    val company: Company,
    /** Distinguishes repeated printed card types, such as Idea's two ±₹5 types. */
    val movementTypeIndex: Int,
    val movement: Int
) {
    init {
        require(movementTypeIndex in company.movementMagnitudes.indices)
        require(movement == company.movementMagnitudes[movementTypeIndex] ||
            movement == -company.movementMagnitudes[movementTypeIndex]) {
            "Movement must match the selected approved card type."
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
                company.movementMagnitudes.forEachIndexed { typeIndex, magnitude ->
                    add(SharePriceCard(company, typeIndex, magnitude))
                    add(SharePriceCard(company, typeIndex, -magnitude))
                }
            }
        }.flatMap { card -> List(copies) { card } }
    }

    /** Stable physical IDs let cards move between hands, draw pile and discard pile without duplication. */
    fun sharePriceCardInstances(playerCount: Int): List<SharePriceCardInstance> =
        sharePriceCards(playerCount).mapIndexed { index, card -> SharePriceCardInstance("share-price-${index + 1}", card) }

    fun currencyCards(playerCount: Int): List<CurrencyCard> {
        require(playerCount in 2..10) { "A game requires 2 to 10 players." }
        val copiesPerType = if (playerCount <= 6) 4 else 8
        return CurrencyCard.entries.flatMap { card -> List(copiesPerType) { card } }
    }

    /** Complete approved inventory: share-price, currency and special cards in one deck. */
    fun mixedCardInstances(playerCount: Int): List<MixedGameCard> {
        val share = sharePriceCardInstances(playerCount).map { MixedGameCard(it.cardId, sharePriceCard = it.card) }
        val currencyCopies = currencyCards(playerCount).mapIndexed { index, card ->
            MixedGameCard("currency-${index + 1}", currencyCard = card)
        }
        val specialCopies = specialCards(playerCount).mapIndexed { index, card ->
            MixedGameCard("special-${index + 1}", specialCardType = card)
        }
        return share + currencyCopies + specialCopies
    }

    fun specialCards(playerCount: Int): List<SpecialCardType> {
        require(playerCount in 2..10) { "A game requires 2 to 10 players." }
        val copiesPerType = if (playerCount <= 6) 2 else 4
        return SpecialCardType.entries.flatMap { type -> List(copiesPerType) { type } }
    }
}
