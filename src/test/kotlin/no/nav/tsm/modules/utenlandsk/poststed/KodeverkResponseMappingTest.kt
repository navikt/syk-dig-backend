package no.nav.tsm.modules.utenlandsk.poststed

import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.modules.utenlandsk.poststed.client.GetKodeverkKoderBetydningerResponse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KodeverkResponseMappingTest {
    @Test
    fun kodeverkresponseMappesRiktig() {
        val kodeverkrespons =
            jsonMapper.readValue(
                KodeverkResponseMappingTest::class
                    .java
                    .getResourceAsStream("/kodeverkrespons.json"),
                GetKodeverkKoderBetydningerResponse::class.java,
            )

        val postinformasjonListe = kodeverkrespons.toPostInformasjonListe()
        assertEquals("ULEFOSS", postinformasjonListe.find { it.postnummer == "3831" }?.poststed)
    }
}
