package no.nav.sykdig.utenlandsk.kafka

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import no.nav.syfo.oppgave.saf.model.DokumentMedTittel
import no.nav.sykdig.IntegrationTest
import no.nav.sykdig.shared.metrics.MetricRegister
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock

class MottaOppgaverFraKafkaTest : IntegrationTest() {
    private val mottaOppgaverFraKafka =
        MottaOppgaverFraKafka(
            "dev-gcp",
            oppgaveRepository,
            MetricRegister(SimpleMeterRegistry()),
            mock(),
            mock(),
        )

    @Test
    fun testReposistory() = runBlocking {
        val sykmeldingId = UUID.randomUUID().toString()
        val digitaliseringsoppgaveScanning =
            DigitaliseringsoppgaveScanning(
                oppgaveId = "1234",
                fnr = "12345678910",
                journalpostId = "11",
                dokumentInfoId = null,
                type = "UTLAND",
                dokumenter = emptyList(),
            )

        mottaOppgaverFraKafka.lagre(digitaliseringsoppgaveScanning, sykmeldingId)

        val oppgave = oppgaveRepository.getOppgave("1234")

        assertEquals("1234", oppgave!!.oppgaveId)
        assertEquals("12345678910", oppgave.fnr)
        assertEquals("11", oppgave.journalpostId)
        assertEquals(null, oppgave.dokumentInfoId)
        assertEquals(LocalDate.now(), oppgave.opprettet.toLocalDate())
        assertEquals(null, oppgave.ferdigstilt)
        assertEquals(sykmeldingId, oppgave.sykmeldingId.toString())
        assertEquals("UTLAND", oppgave.type)
        assertEquals(null, oppgave.sykmelding)
        assertEquals("syk-dig-backend", oppgave.endretAv)
        assertEquals(LocalDate.now(), oppgave.timestamp.toLocalDate())
    }

    @Test
    fun testInsertWithMultipleDocuments() = runBlocking {
        val sykmeldingId = UUID.randomUUID().toString()
        val digitaliseringsoppgaveScanning =
            DigitaliseringsoppgaveScanning(
                oppgaveId = "12345",
                fnr = "12345678910",
                journalpostId = "11",
                dokumentInfoId = null,
                type = "UTLAND",
                dokumenter =
                    listOf(
                        DokumentMedTittel(tittel = "tittel", dokumentInfoId = "id"),
                        DokumentMedTittel(tittel = "tittel-2", dokumentInfoId = "id-2"),
                    ),
            )

        mottaOppgaverFraKafka.lagre(digitaliseringsoppgaveScanning, sykmeldingId)
        val lagretOppdave = oppgaveRepository.getOppgave("12345")
        assertEquals(2, lagretOppdave?.dokumenter?.size)
    }
}
