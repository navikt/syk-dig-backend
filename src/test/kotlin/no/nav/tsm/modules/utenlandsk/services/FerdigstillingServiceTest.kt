package no.nav.tsm.modules.utenlandsk.services

import java.time.LocalDate
import java.time.Month
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.*
import kotlinx.coroutines.runBlocking
import no.nav.sykdig.generated.types.DiagnoseInput
import no.nav.sykdig.generated.types.PeriodeInput
import no.nav.sykdig.generated.types.PeriodeType
import no.nav.tsm.IntegrationTest
import no.nav.tsm.core.common.AktivitetIkkeMulig
import no.nav.tsm.core.common.AvsenderSystem
import no.nav.tsm.core.common.Diagnose
import no.nav.tsm.core.common.KontaktMedPasient
import no.nav.tsm.core.common.Periode
import no.nav.tsm.core.common.SporsmalSvar
import no.nav.tsm.core.kafka.SykmeldingProducer
import no.nav.tsm.modules.dokarkiv.DocumentService
import no.nav.tsm.modules.dokarkiv.DokarkivClient
import no.nav.tsm.modules.gosys.OppgaveClient
import no.nav.tsm.modules.nasjonal.db.models.NasjonalManuellOppgaveDAO
import no.nav.tsm.modules.nasjonal.db.models.Utfall
import no.nav.tsm.modules.nasjonal.domain.PapirSmRegistering
import no.nav.tsm.modules.pdl.Bostedsadresse
import no.nav.tsm.modules.pdl.Navn
import no.nav.tsm.modules.pdl.Person
import no.nav.tsm.modules.saf.SafJournalpostGraphQlClient
import no.nav.tsm.modules.saf.graphql.AvsenderMottaker
import no.nav.tsm.modules.saf.graphql.AvsenderMottakerIdType
import no.nav.tsm.modules.saf.graphql.CHANNEL_SCAN_IM
import no.nav.tsm.modules.saf.graphql.Journalstatus
import no.nav.tsm.modules.saf.graphql.SafJournalpost
import no.nav.tsm.modules.saf.graphql.SafQueryJournalpost
import no.nav.tsm.modules.saf.graphql.TEMA_SYKMELDING
import no.nav.tsm.modules.utenlandsk.domain.FerdistilltRegisterOppgaveValues
import no.nav.tsm.modules.utenlandsk.mapping.mapToReceivedSykmelding
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.mockito.Mockito.verify
import org.mockito.kotlin.mock

class FerdigstillingServiceTest : IntegrationTest() {
    private val safJournalpostGraphQlClient = mock<SafJournalpostGraphQlClient>()
    private val dokarkivClient = mock<DokarkivClient>()
    private val oppgaveClient = mock<OppgaveClient>()
    private val sykmeldingOKProducer = mock<SykmeldingProducer>()
    private val ferdigstillingService =
        FerdigstillingService(
            safJournalpostGraphQlClient,
            dokarkivClient,
            oppgaveClient,
            sykmeldingOKProducer,
            DocumentService(oppgaveRepository, dokarkivClient, db),
        )

    @Test
    fun ferdigstillUtenlandskOppgaveOppdatererDokarkivOppgaveOgTopic() = runBlocking {
        val sykmeldingId = UUID.randomUUID()
        val journalpostId = "9898"
        val dokumentInfoId = "111"
        val journalpost =
            SafQueryJournalpost(
                journalpost =
                    SafJournalpost(
                        tittel = "tittel",
                        journalstatus = Journalstatus.JOURNALFOERT,
                        avsenderMottaker =
                            AvsenderMottaker(
                                id = "12345678910",
                                navn = "Fornavn Etternavn",
                                type = AvsenderMottakerIdType.FNR,
                                land = null,
                            ),
                        dokumenter = emptyList(),
                        bruker = null,
                        tema = TEMA_SYKMELDING,
                        kanal = CHANNEL_SCAN_IM,
                        journalposttype = null,
                        journalfortAvNavn = "tsm:journey",
                    )
            )
        Mockito.`when`(safJournalpostGraphQlClient.getJournalpost(journalpostId)).thenAnswer {
            journalpost
        }
        Mockito.`when`(safJournalpostGraphQlClient.erFerdigstilt(journalpost)).thenAnswer { false }
        Mockito.`when`(safJournalpostGraphQlClient.getAvsenderMottar(journalpost)).thenAnswer {
            AvsenderMottaker(
                id = "12345678910",
                navn = "Fornavn Etternavn",
                type = AvsenderMottakerIdType.FNR,
                land = null,
            )
        }

        val perioder =
            listOf(
                Periode(
                    fom = LocalDate.now().minusMonths(1),
                    tom = LocalDate.now().minusWeeks(2),
                    aktivitetIkkeMulig =
                        AktivitetIkkeMulig(medisinskArsak = null, arbeidsrelatertArsak = null),
                    avventendeInnspillTilArbeidsgiver = null,
                    behandlingsdager = null,
                    gradert = null,
                    reisetilskudd = false,
                )
            )

        val validatedValues =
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
                folkeRegistertAdresseErBrakkeEllerTilsvarende = true,
                erAdresseUtland = null,
            )

        val sykmeldt =
            Person(
                fnr = "12345678910",
                navn = Navn("Fornavn", null, "Etternavn"),
                aktorId = "aktorid",
                bostedsadresse = null,
                oppholdsadresse = null,
                fodselsdato = LocalDate.of(1970, 1, 1),
            )

        ferdigstillingService.ferdigstillUtenlandskOppgave(
            enhet = "2990",
            oppgave =
                createDigitalseringsoppgaveDbModel(
                    oppgaveId = "123",
                    fnr = "12345678910",
                    sykmeldingId = sykmeldingId,
                    journalpostId = journalpostId,
                    dokumentInfoId = dokumentInfoId,
                ),
            sykmeldt = sykmeldt,
            validatedValues = validatedValues,
        )

        verify(dokarkivClient)
            .oppdaterOgFerdigstillUtenlandskJournalpost(
                "SWE",
                "12345678910",
                "2990",
                "111",
                journalpostId,
                sykmeldingId.toString(),
                perioder,
                "scanning",
                null,
                journalpost,
                "Fornavn Etternavn",
            )
        verify(oppgaveClient).ferdigstillOppgave("123", sykmeldingId.toString(), "2990")
        verify(sykmeldingOKProducer)
            .send(
                org.mockito.kotlin.check { assertEquals(sykmeldingId.toString(), it.sykmelding.id) }
            )
    }

    @Test
    fun `map utenlandsk sykmelding to receivedSykmelding`() {
        val fnrPasient = "12345678910"
        val fnrLege = ""
        val sykmeldingId = UUID.randomUUID()
        val journalPostId = "452234"
        val hoveddiagnose =
            Diagnose(
                system = "ICD10",
                kode = "A070",
                tekst = "Balantidiasis Dysenteri som skyldes Balantidium",
            )

        val datoOpprettet = OffsetDateTime.parse("2022-11-14T12:00:00Z")
        val behandletTidspunkt = OffsetDateTime.parse("2022-10-26T12:00:00Z")

        val validatedValues =
            FerdistilltRegisterOppgaveValues(
                fnrPasient = fnrPasient,
                behandletTidspunkt = behandletTidspunkt,
                skrevetLand = "POL",
                perioder =
                    listOf(
                        PeriodeInput(
                            type = PeriodeType.AKTIVITET_IKKE_MULIG,
                            fom = LocalDate.of(2019, Month.AUGUST, 15),
                            tom = LocalDate.of(2019, Month.SEPTEMBER, 30),
                            grad = null,
                        )
                    ),
                hovedDiagnose =
                    DiagnoseInput(kode = hoveddiagnose.kode, system = hoveddiagnose.system),
                biDiagnoser = emptyList(),
                folkeRegistertAdresseErBrakkeEllerTilsvarende = false,
                erAdresseUtland = null,
            )

        val person =
            Person(
                fnrPasient,
                Navn("fornavn", null, "etternavn"),
                "aktorid",
                Bostedsadresse(null, null, null, null, null),
                null,
                LocalDate.of(1970, 1, 1),
            )

        val receivedSykmelding =
            mapToReceivedSykmelding(
                validatedValues,
                person,
                sykmeldingId.toString(),
                journalPostId,
                datoOpprettet.toLocalDateTime(),
            )

        assertEquals(fnrPasient, receivedSykmelding.personNrPasient)
        assertEquals(fnrLege, receivedSykmelding.personNrLege)
        assertEquals(sykmeldingId.toString(), receivedSykmelding.navLogId)
        assertEquals(sykmeldingId.toString(), receivedSykmelding.msgId)
        assertEquals("", receivedSykmelding.legekontorOrgName)
        assertEquals(datoOpprettet.toLocalDateTime(), receivedSykmelding.mottattDato)
        assertEquals(null, receivedSykmelding.tssid)
        assertEquals("aktorid", receivedSykmelding.sykmelding.pasientAktoerId)
        assertEquals(
            Diagnose(system = "2.16.578.1.12.4.1.1.7110", kode = "A070", tekst = "Balantidiasis"),
            receivedSykmelding.sykmelding.medisinskVurdering.hovedDiagnose,
        )

        assertEquals(false, receivedSykmelding.sykmelding.skjermesForPasient)
        assertEquals(1, receivedSykmelding.sykmelding.perioder.size)
        assertEquals(null, receivedSykmelding.sykmelding.prognose)
        assertEquals(
            emptyMap<String, Map<String, SporsmalSvar>>(),
            receivedSykmelding.sykmelding.utdypendeOpplysninger,
        )
        assertEquals(null, receivedSykmelding.sykmelding.tiltakArbeidsplassen)
        assertEquals(null, receivedSykmelding.sykmelding.tiltakNAV)
        assertEquals(null, receivedSykmelding.sykmelding.andreTiltak)
        assertEquals(null, receivedSykmelding.sykmelding.meldingTilNAV?.bistandUmiddelbart)
        assertEquals(null, receivedSykmelding.sykmelding.meldingTilArbeidsgiver)
        assertEquals(KontaktMedPasient(null, null), receivedSykmelding.sykmelding.kontaktMedPasient)

        assertEquals(
            behandletTidspunkt.toLocalDateTime(),
            receivedSykmelding.sykmelding.behandletTidspunkt,
        )
        assertEquals(
            AvsenderSystem("syk-dig", journalPostId),
            receivedSykmelding.sykmelding.avsenderSystem,
        )
        assertEquals(LocalDate.of(2019, 8, 15), receivedSykmelding.sykmelding.syketilfelleStartDato)
        assertEquals(datoOpprettet.toLocalDateTime(), receivedSykmelding.sykmelding.signaturDato)
        assertEquals(null, receivedSykmelding.sykmelding.navnFastlege)
    }

    @Test
    fun `map utenlandsk sykmelding with gradert periode to receivedSykmelding with gradert periode`() {
        val fnrPasient = "12345678910"
        val sykmeldingId = UUID.randomUUID()
        val journalPostId = "452234"
        val hoveddiagnose =
            Diagnose(
                system = "ICD10",
                kode = "A070",
                tekst = "Balantidiasis Dysenteri som skyldes Balantidium",
            )

        val datoOpprettet = OffsetDateTime.parse("2022-11-14T12:00:00Z")
        val behandletTidspunkt = OffsetDateTime.parse("2022-10-26T12:00:00Z")

        val validatedValues =
            FerdistilltRegisterOppgaveValues(
                fnrPasient = fnrPasient,
                behandletTidspunkt = behandletTidspunkt,
                skrevetLand = "POL",
                perioder =
                    listOf(
                        PeriodeInput(
                            type = PeriodeType.GRADERT,
                            fom = LocalDate.of(2019, Month.AUGUST, 15),
                            tom = LocalDate.of(2019, Month.SEPTEMBER, 30),
                            grad = 69,
                        )
                    ),
                hovedDiagnose =
                    DiagnoseInput(kode = hoveddiagnose.kode, system = hoveddiagnose.system),
                biDiagnoser = emptyList(),
                folkeRegistertAdresseErBrakkeEllerTilsvarende = false,
                erAdresseUtland = null,
            )

        val person =
            Person(
                fnrPasient,
                Navn("fornavn", null, "etternavn"),
                "aktorid",
                Bostedsadresse(null, null, null, null, null),
                null,
                LocalDate.of(1970, 1, 1),
            )

        val receivedSykmelding =
            mapToReceivedSykmelding(
                validatedValues,
                person,
                sykmeldingId.toString(),
                journalPostId,
                datoOpprettet.toLocalDateTime(),
            )

        assertEquals(1, receivedSykmelding.sykmelding.perioder.size)
        assertNotNull(receivedSykmelding.sykmelding.perioder.first().gradert)
    }

    @Test
    fun `should throw illegal state if it tries to map a bad gradert periode`() {
        val fnrPasient = "12345678910"
        val sykmeldingId = UUID.randomUUID()
        val journalPostId = "452234"
        val hoveddiagnose =
            Diagnose(
                system = "ICD10",
                kode = "A070",
                tekst = "Balantidiasis Dysenteri som skyldes Balantidium",
            )

        val datoOpprettet = OffsetDateTime.parse("2022-11-14T12:00:00Z")
        val behandletTidspunkt = OffsetDateTime.parse("2022-10-26T12:00:00Z")

        val validatedValues =
            FerdistilltRegisterOppgaveValues(
                fnrPasient = fnrPasient,
                behandletTidspunkt = behandletTidspunkt,
                skrevetLand = "POL",
                perioder =
                    listOf(
                        PeriodeInput(
                            type = PeriodeType.GRADERT,
                            fom = LocalDate.of(2019, Month.AUGUST, 15),
                            tom = LocalDate.of(2019, Month.SEPTEMBER, 30),
                            grad = 120,
                        )
                    ),
                hovedDiagnose =
                    DiagnoseInput(kode = hoveddiagnose.kode, system = hoveddiagnose.system),
                biDiagnoser = emptyList(),
                folkeRegistertAdresseErBrakkeEllerTilsvarende = false,
                erAdresseUtland = null,
            )

        val person =
            Person(
                fnrPasient,
                Navn("fornavn", null, "etternavn"),
                "aktorid",
                Bostedsadresse(null, null, null, null, null),
                null,
                LocalDate.of(1970, 1, 1),
            )

        val exception =
            assertThrows(IllegalStateException::class.java) {
                mapToReceivedSykmelding(
                    validatedValues,
                    person,
                    sykmeldingId.toString(),
                    journalPostId,
                    datoOpprettet.toLocalDateTime(),
                )
            }
        assertEquals(exception.message, "Gradert sykmelding må ha grad")
    }

    @Test
    fun `ferdigstill oppgave gosys`() = runBlocking {
        val oppgaveId = 444
        nasjonalOppgaveRepository.save(nasjonalOppgave(null, oppgaveId))
        val oppgave = nasjonalOppgaveRepository.findByOppgaveId(oppgaveId)

        requireNotNull(oppgave)
        val updatedOppgave =
            oppgave.copy(
                utfall = Utfall.SENDT_TIL_GOSYS.toString(),
                ferdigstilt = true,
                ferdigstiltAv = "nav-ident@mail.no",
            )

        val ferdigstiltOppgave = nasjonalOppgaveRepository.save(updatedOppgave)

        requireNotNull(ferdigstiltOppgave)
        assertEquals(ferdigstiltOppgave.oppgaveId, 444)
        assertEquals(ferdigstiltOppgave.utfall, Utfall.SENDT_TIL_GOSYS.toString())
        assertEquals(ferdigstiltOppgave.ferdigstilt, true)
        assertEquals(ferdigstiltOppgave.ferdigstiltAv, "nav-ident@mail.no")
    }

    fun nasjonalOppgave(id: UUID?, oppgaveId: Int): NasjonalManuellOppgaveDAO {
        return NasjonalManuellOppgaveDAO(
            id = id,
            sykmeldingId = "987",
            journalpostId = "123",
            fnr = "fnr",
            aktorId = "aktor",
            dokumentInfoId = "123",
            datoOpprettet = OffsetDateTime.now(),
            oppgaveId = oppgaveId,
            papirSmRegistrering =
                PapirSmRegistering(
                    journalpostId = "123",
                    oppgaveId = "123",
                    fnr = "fnr",
                    aktorId = "aktor",
                    dokumentInfoId = "123",
                    datoOpprettet = OffsetDateTime.now(),
                    sykmeldingId = "123",
                    syketilfelleStartDato = LocalDate.now(),
                    arbeidsgiver = null,
                    medisinskVurdering = null,
                    skjermesForPasient = null,
                    perioder = null,
                    prognose = null,
                    utdypendeOpplysninger = null,
                    tiltakNAV = null,
                    tiltakArbeidsplassen = null,
                    andreTiltak = null,
                    meldingTilNAV = null,
                    meldingTilArbeidsgiver = null,
                    kontaktMedPasient = null,
                    behandletTidspunkt = null,
                    behandler = null,
                ),
            utfall = null,
            ferdigstiltAv = null,
            datoFerdigstilt = null,
            avvisningsgrunn = null,
        )
    }
}
