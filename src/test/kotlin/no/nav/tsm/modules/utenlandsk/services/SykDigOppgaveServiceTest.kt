package no.nav.tsm.modules.utenlandsk.services

import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import no.nav.sykdig.generated.types.DiagnoseInput
import no.nav.sykdig.generated.types.PeriodeInput
import no.nav.sykdig.generated.types.PeriodeType
import no.nav.tsm.IntegrationTest
import no.nav.tsm.modules.gosys.OppgaveClient
import no.nav.tsm.modules.pdl.Navn
import no.nav.tsm.modules.pdl.Person
import no.nav.tsm.modules.utenlandsk.domain.FerdistilltRegisterOppgaveValues
import no.nav.tsm.modules.utenlandsk.domain.UferdigRegisterOppgaveValues
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock

class SykDigOppgaveServiceTest : IntegrationTest() {
    private val sykDigOppgaveService =
        SykDigOppgaveService(oppgaveRepository, mock(), mock<OppgaveClient>(), db)

    @BeforeEach
    fun setup() =
        runBlocking<Unit> {
            oppgaveRepository.lagreOppgave(
                createDigitalseringsoppgaveDbModel(oppgaveId = "123", fnr = "12345678910")
            )
        }

    @Test
    fun henterOppgaveFraDb() = runBlocking {
        val oppgave = sykDigOppgaveService.getOppgave("123")

        assertEquals("12345678910", oppgave.fnr)
        assertEquals("12345678910", oppgave.fnr)
        assertEquals("A123456", oppgave.endretAv)
        assertEquals("UTLAND", oppgave.type)
        assertEquals(null, oppgave.sykmelding)
        assertEquals(null, oppgave.ferdigstilt)
    }

    @Test
    fun oppdatererOppgaveIDb() = runBlocking {
        sykDigOppgaveService.updateOppgave(
            oppgaveId = "123",
            registerOppgaveValues =
                UferdigRegisterOppgaveValues(
                    fnrPasient = "12345678910",
                    skrevetLand = "SWE",
                    hovedDiagnose = DiagnoseInput("A070", "ICD10"),
                    behandletTidspunkt = null,
                    perioder = null,
                    biDiagnoser = null,
                    folkeRegistertAdresseErBrakkeEllerTilsvarende = false,
                    erAdresseUtland = null,
                ),
            navEpost = "X987654",
        )

        val oppdatertOppgave = sykDigOppgaveService.getOppgave("123")

        assertEquals("12345678910", oppdatertOppgave.fnr)
        assertEquals("X987654", oppdatertOppgave.endretAv)
        assertEquals("UTLAND", oppdatertOppgave.type)
        assertEquals("12345678910", oppdatertOppgave.sykmelding?.fnrPasient)
        assertEquals("SWE", oppdatertOppgave.sykmelding?.utenlandskSykmelding?.land)
        assertEquals(
            "A070",
            oppdatertOppgave.sykmelding?.sykmelding?.medisinskVurdering?.hovedDiagnose?.kode,
        )
        assertEquals(null, oppdatertOppgave.ferdigstilt)
    }

    @Test
    fun ferdigstillerOppgaveIDb() = runBlocking {
        sykDigOppgaveService.ferdigstillUtenlandskAvvistOppgave(
            oppgave = createDigitalseringsoppgaveDbModel(oppgaveId = "123", fnr = "12345678910"),
            navEpost = "X987654",
            values =
                FerdistilltRegisterOppgaveValues(
                    fnrPasient = "12345678910",
                    behandletTidspunkt = OffsetDateTime.now(ZoneOffset.UTC),
                    skrevetLand = "SWE",
                    perioder =
                        listOf(
                            PeriodeInput(
                                PeriodeType.AKTIVITET_IKKE_MULIG,
                                LocalDate.now().minusMonths(1),
                                LocalDate.now().minusWeeks(2),
                            )
                        ),
                    hovedDiagnose = DiagnoseInput("A070", "ICD10"),
                    biDiagnoser = emptyList(),
                    folkeRegistertAdresseErBrakkeEllerTilsvarende = false,
                    erAdresseUtland = null,
                ),
            enhetId = "2990",
            sykmeldt =
                Person(
                    fnr = "12345678910",
                    navn = Navn("Fornavn", null, "Etternavn"),
                    aktorId = "aktorid",
                    bostedsadresse = null,
                    oppholdsadresse = null,
                    fodselsdato = LocalDate.of(1980, 5, 5),
                ),
        )

        val oppdatertOppgave = sykDigOppgaveService.getOppgave("123")
        assertEquals("12345678910", oppdatertOppgave.fnr)
        assertEquals("X987654", oppdatertOppgave.endretAv)
        assertEquals("UTLAND", oppdatertOppgave.type)
        assertEquals("12345678910", oppdatertOppgave.sykmelding?.fnrPasient)
        assertEquals("SWE", oppdatertOppgave.sykmelding?.utenlandskSykmelding?.land)
        assertEquals(
            "A070",
            oppdatertOppgave.sykmelding?.sykmelding?.medisinskVurdering?.hovedDiagnose?.kode,
        )
        assertNotEquals(null, oppdatertOppgave.ferdigstilt)
    }
}
