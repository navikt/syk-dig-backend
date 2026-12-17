package no.nav.tsm.modules.utenlandsk.db

import java.util.UUID
import kotlinx.coroutines.runBlocking
import no.nav.tsm.IntegrationTest
import no.nav.tsm.modules.utenlandsk.poststed.PostInformasjon
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class PoststedRepositoryTest : IntegrationTest() {
    private val poststedRepository = PoststedRepository(db)

    @BeforeEach
    fun before() = runBlocking {
        poststedRepository.oppdaterPoststed(
            listOf(
                PostInformasjon("0484", "OSLO"),
                PostInformasjon("5341", "STRAUME"),
                PostInformasjon("5365", "TURØY"),
                PostInformasjon("5449", "BØMLO"),
                PostInformasjon("9609", "NORDRE SEILAND"),
            ),
            UUID.randomUUID(),
        )
    }

    @Test
    fun getPoststedHenterPoststed() = runBlocking {
        val poststed = poststedRepository.getPoststed("5341")

        assertEquals("STRAUME", poststed)
    }

    @Test
    fun getPoststedGirNullHvisPostnummerIkkeFinnes() = runBlocking {
        val poststed = poststedRepository.getPoststed("0101")

        assertEquals(null, poststed)
    }

    @Test
    fun getAllePoststederHenterAllePoststeder() = runBlocking {
        val allePoststeder = poststedRepository.getAllePoststeder()

        assertEquals(5, allePoststeder.size)
    }

    @Test
    fun oppdaterPoststedSletterPoststed() = runBlocking {
        poststedRepository.oppdaterPoststed(
            listOf(
                PostInformasjon("0484", "OSLO"),
                PostInformasjon("5365", "TURØY"),
                PostInformasjon("5449", "BØMLO"),
                PostInformasjon("9609", "NORDRE SEILAND"),
            ),
            UUID.randomUUID(),
        )

        val allePoststeder = poststedRepository.getAllePoststeder()
        assertEquals(4, allePoststeder.size)
        assertEquals(null, allePoststeder.find { it.postnummer == "5341" })
    }

    @Test
    fun oppdaterPoststedLeggerTilPoststed() = runBlocking {
        poststedRepository.oppdaterPoststed(
            listOf(
                PostInformasjon("0484", "OSLO"),
                PostInformasjon("0502", "OSLO"),
                PostInformasjon("5341", "STRAUME"),
                PostInformasjon("5365", "TURØY"),
                PostInformasjon("5449", "BØMLO"),
                PostInformasjon("9609", "NORDRE SEILAND"),
            ),
            UUID.randomUUID(),
        )

        val allePoststeder = poststedRepository.getAllePoststeder()
        assertEquals(6, allePoststeder.size)
        assertEquals("OSLO", allePoststeder.find { it.postnummer == "0502" }?.poststed)
    }

    @Test
    fun oppdaterPoststedSletterLeggerTilOgOppdatererPoststed() = runBlocking {
        poststedRepository.oppdaterPoststed(
            listOf(
                PostInformasjon("0484", "OSLO"),
                PostInformasjon("0502", "OSLO"),
                PostInformasjon("5341", "STRAUME"),
                PostInformasjon("5365", "TURØY"),
                PostInformasjon("9609", "SENJA"),
            ),
            UUID.randomUUID(),
        )

        val allePoststeder = poststedRepository.getAllePoststeder()
        assertEquals(5, allePoststeder.size)
        assertEquals("OSLO", allePoststeder.find { it.postnummer == "0502" }?.poststed)
        assertEquals(null, allePoststeder.find { it.postnummer == "5449" })
        assertEquals("SENJA", allePoststeder.find { it.postnummer == "9609" }?.poststed)
    }

    @Test
    fun oppdaterPoststedEndrerIngentingHvisIngenEndringer() = runBlocking {
        val allePoststeder = poststedRepository.getAllePoststeder()

        poststedRepository.oppdaterPoststed(
            listOf(
                PostInformasjon("0484", "OSLO"),
                PostInformasjon("5341", "STRAUME"),
                PostInformasjon("5365", "TURØY"),
                PostInformasjon("5449", "BØMLO"),
                PostInformasjon("9609", "NORDRE SEILAND"),
            ),
            UUID.randomUUID(),
        )

        val allePoststederOppdatert = poststedRepository.getAllePoststeder()
        assertEquals(allePoststeder, allePoststederOppdatert)
    }
}
