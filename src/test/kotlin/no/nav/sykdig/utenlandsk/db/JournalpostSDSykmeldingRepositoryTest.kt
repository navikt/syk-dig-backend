package no.nav.sykdig.utenlandsk.db

import kotlinx.coroutines.runBlocking
import no.nav.sykdig.IntegrationTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class JournalpostSDSykmeldingRepositoryTest : IntegrationTest() {
    @Test
    fun shouldGetNullWhenNotCreated() = runBlocking {
        val journalpostSykmelding = journalpostSykmeldingRepository.getJournalpostSykmelding("123")
        assertEquals(null, journalpostSykmelding)
    }

    @Test
    fun insertJournalpostSykmelding() = runBlocking {
        val inserted = journalpostSykmeldingRepository.insertJournalpostId("1234")
        assertEquals(1, inserted)
    }

    @Test
    fun insertAndGetJournalpost() = runBlocking {
        val inserted = journalpostSykmeldingRepository.insertJournalpostId("123456")
        assertEquals(1, inserted)
        val journalpostSykmelding =
            journalpostSykmeldingRepository.getJournalpostSykmelding("123456")
        assertEquals("123456", journalpostSykmelding?.journalpostId)
        assertNotNull(journalpostSykmelding?.created)
    }
}
