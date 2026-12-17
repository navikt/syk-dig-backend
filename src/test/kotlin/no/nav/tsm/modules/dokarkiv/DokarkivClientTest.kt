package no.nav.tsm.modules.dokarkiv

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock

class DokarkivClientTest {
    private val dokarkivClient = DokarkivClient(mock())

    @Test
    fun `Should find Bahamas as country name`() {
        val landAlpha3 = "BHS"

        val landName = dokarkivClient.findCountryName(landAlpha3)

        assertEquals("Bahamas", landName)
    }

    @Test
    fun `Should find bs as country alpha2`() {
        val landAlpha3 = "BHS"

        val landAlpha2 = dokarkivClient.mapFromAlpha3Toalpha2(landAlpha3)

        assertEquals("bs", landAlpha2)
    }
}
