package sharemarketking.game

import kotlin.test.Test
import kotlin.test.assertEquals

class CompanyTest {
    @Test
    fun `all seven approved companies have the correct opening prices`() {
        assertEquals(
            listOf(10, 25, 40, 50, 60, 75, 90),
            Company.entries.map { it.openingPrice }
        )
    }

    @Test
    fun `new players start with 700 rupees`() {
        assertEquals(700, PlayerState(PlayerId("starting-cash-test")).cash)
    }

    @Test
    fun `all approved companies and share limit are represented`() {
        assertEquals(7, Company.entries.size)
        assertEquals(200, Company.MAX_SHARES_PER_PLAYER_PER_COMPANY)
    }
}
