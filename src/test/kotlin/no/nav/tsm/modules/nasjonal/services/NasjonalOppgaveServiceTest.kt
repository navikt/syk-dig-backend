package no.nav.tsm.modules.nasjonal.services

import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.runBlocking
import no.nav.sykdig.generated.types.LagreNasjonalOppgaveStatus
import no.nav.sykdig.generated.types.LagreNasjonalOppgaveStatusEnum
import no.nav.tsm.IntegrationTest
import no.nav.tsm.core.auth.RequestUser
import no.nav.tsm.core.utils.LoggingMeta
import no.nav.tsm.core.utils.getLoggingMeta
import no.nav.tsm.modules.dokarkiv.DokarkivClient
import no.nav.tsm.modules.gosys.OppgaveClient
import no.nav.tsm.modules.gosys.domain.NasjonalOppgaveResponse
import no.nav.tsm.modules.nasjonal.domain.Sykmelder
import no.nav.tsm.modules.nasjonal.helsenett.SykmelderService
import no.nav.tsm.modules.nasjonal.util.testDataPapirManuellOppgave
import no.nav.tsm.modules.saf.SafJournalpostGraphQlClient
import no.nav.tsm.modules.saf.SafJournalpostService
import no.nav.tsm.modules.saf.graphql.*
import no.nav.tsm.modules.utenlandsk.domain.OppgaveDbModel
import no.nav.tsm.modules.utenlandsk.services.JournalpostService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.mock

class NasjonalOppgaveServiceTest : IntegrationTest() {
    private val user = RequestUser("navEmail", "navIdent", emptySet(), "test-token")
    private val safJournalpostGraphQlClient = mock<SafJournalpostGraphQlClient>()
    private val dokarkivClient = mock<DokarkivClient>()
    private val sykmelderService = mock<SykmelderService>()
    private val oppgaveClient = mock<OppgaveClient>()
    private val journalpostService =
        JournalpostService(
            mock(),
            mock(),
            mock(),
            journalpostSykmeldingRepository,
            mock(),
            SafJournalpostService(safJournalpostGraphQlClient),
            dokarkivClient,
        )
    private val ferdigstilling =
        NasjonalFerdigstillingService(
            journalpostService,
            mock(),
            sykmelderService,
            oppgaveClient,
            mock(),
            mock(),
            nasjonalDbService,
            mock(),
        )
    private val nasjonalOppgaveService =
        NasjonalOppgaveService(mock(), ferdigstilling, mock(), mock(), nasjonalDbService)

    @Test
    fun `avvis oppgave blir oppdatert og lagra i DB`() =
        runBlocking(user) {
            val oppgaveId = "123"
            val avvisningsgrunn = "MANGLENDE_DIAGNOSE"
            val originalOppgave = nasjonalDbService.saveOppgave(testDataPapirManuellOppgave(123))

            Mockito.`when`(
                    dokarkivClient.oppdaterOgFerdigstillNasjonalJournalpost(
                        journalpostId = any(),
                        dokumentInfoId = any(),
                        pasientFnr = any(),
                        sykmeldingId = any(),
                        sykmelder = any(),
                        navEnhet = any(),
                        avvist = any(),
                        perioder = any(),
                    )
                )
                .thenReturn(null)

            val loggingMeta = getLoggingMeta("sykmeldingId", testDataOppgaveDbModel("oppgaveId"))
            assertEquals(testDataLoggingMeta(), loggingMeta)
            Mockito.`when`(sykmelderService.getSykmelderForAvvistOppgave(any(), any(), any()))
                .thenReturn(testDataSykmelder())
            Mockito.`when`(safJournalpostGraphQlClient.getJournalpostNasjonal(any()))
                .thenReturn(
                    SafQueryJournalpostNasjonal(SafJournalpostNasjonal(Journalstatus.MOTTATT))
                )
            Mockito.`when`(oppgaveClient.getNasjonalOppgave(any(), any()))
                .thenReturn(
                    NasjonalOppgaveResponse(
                        prioritet = "",
                        aktivDato = LocalDate.now(),
                        oppgavetype = "",
                        endretAvEnhetsnr = "2990",
                    )
                )

            assertTrue(originalOppgave.avvisningsgrunn == null)
            val avvistOppgave =
                nasjonalOppgaveService.avvisOppgave(oppgaveId, avvisningsgrunn, "enhet")
            val saved = nasjonalDbService.getOppgaveByOppgaveId(oppgaveId)
            assertEquals(user.navIdent, saved?.ferdigstiltAv)
            assertEquals(avvisningsgrunn, saved?.avvisningsgrunn)
            assertEquals(
                avvistOppgave,
                LagreNasjonalOppgaveStatus(
                    oppgaveId = oppgaveId,
                    status = LagreNasjonalOppgaveStatusEnum.AVVIST,
                ),
            )
        }

    private fun testDataOppgaveDbModel(oppgaveId: String): OppgaveDbModel {
        return OppgaveDbModel(
            oppgaveId = oppgaveId,
            fnr = "fnr",
            journalpostId = "jpdId",
            dokumentInfoId = "DokInfoId",
            dokumenter = emptyList(),
            opprettet = OffsetDateTime.now(),
            ferdigstilt = null,
            tilbakeTilGosys = false,
            avvisingsgrunn = null,
            sykmeldingId = UUID.randomUUID(),
            type = "type",
            sykmelding = null,
            endretAv = "sakebehandler",
            timestamp = OffsetDateTime.now(),
            source = "source",
        )
    }

    fun testDataSykmelder(): Sykmelder {
        return Sykmelder(
            hprNummer = "123",
            fnr = "fnr",
            aktorId = "aktorId",
            fornavn = "fornavn",
            mellomnavn = "mellomnavn",
            etternavn = "etternavn",
            godkjenninger = emptyList(),
        )
    }

    fun testDataLoggingMeta(): LoggingMeta {
        return LoggingMeta(
            mottakId = "sykmeldingId",
            journalpostId = "jpdId",
            dokumentInfoId = "DokInfoId",
            msgId = "sykmeldingId",
            sykmeldingId = "sykmeldingId",
        )
    }
}
