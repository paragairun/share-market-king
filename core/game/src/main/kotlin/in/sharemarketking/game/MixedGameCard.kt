package sharemarketking.game

import kotlinx.serialization.Serializable

/**
 * One physical card in the single shuffled deck. Exactly one card payload is present.
 * ownerId is null while in a draw/discard pile and set while privately dealt.
 */
@Serializable
data class MixedGameCard(
    val cardId: String,
    val sharePriceCard: SharePriceCard? = null,
    val currencyCard: CurrencyCard? = null,
    val specialCardType: SpecialCardType? = null,
    val ownerId: PlayerId? = null
) {
    init {
        require(cardId.isNotBlank())
        require(listOf(sharePriceCard != null, currencyCard != null, specialCardType != null).count { it } == 1) {
            "A mixed-deck card must contain exactly one card type."
        }
    }

    fun withoutOwner(): MixedGameCard = copy(ownerId = null)
}
