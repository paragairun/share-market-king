package in.sharemarketking.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MarketCardDecksTest {
    @Test
    fun `share price deck has 124 cards for two to six players`() {
        val deck = MarketCardDecks.sharePriceCards(6)
        assertEquals(124, deck.size)
        assertEquals(62, deck.distinct().size)
        Company.entries.forEach { company ->
            assertEquals(company.movementMagnitudes.size * 4, deck.count { it.company == company })
        }
    }

    @Test
    fun `share price deck has 248 cards for seven to ten players`() {
        val deck = MarketCardDecks.sharePriceCards(10)
        assertEquals(248, deck.size)
        assertEquals(62, deck.distinct().size)
        Company.entries.forEach { company ->
            assertEquals(company.movementMagnitudes.size * 8, deck.count { it.company == company })
        }
    }

    @Test
    fun `currency deck has approved quantities`() {
        assertEquals(8, MarketCardDecks.currencyCards(2).size)
        assertEquals(16, MarketCardDecks.currencyCards(7).size)
        assertEquals(4, MarketCardDecks.currencyCards(2).count { it == CurrencyCard.POSITIVE_TEN })
        assertEquals(8, MarketCardDecks.currencyCards(7).count { it == CurrencyCard.NEGATIVE_TEN })
    }

    @Test
    fun `special deck has approved quantities for every type`() {
        val small = MarketCardDecks.specialCards(6)
        val large = MarketCardDecks.specialCards(7)
        assertEquals(8, small.size)
        assertEquals(16, large.size)
        SpecialCardType.entries.forEach { type ->
            assertEquals(2, small.count { it == type })
            assertEquals(4, large.count { it == type })
        }
    }

    @Test
    fun `deck builders reject unsupported player counts`() {
        assertFailsWith<IllegalArgumentException> { MarketCardDecks.sharePriceCards(1) }
        assertFailsWith<IllegalArgumentException> { MarketCardDecks.currencyCards(11) }
        assertFailsWith<IllegalArgumentException> { MarketCardDecks.specialCards(0) }
    }
}
