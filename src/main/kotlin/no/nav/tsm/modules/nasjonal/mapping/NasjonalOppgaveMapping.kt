package no.nav.tsm.modules.nasjonal.mapping

import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.*
import no.nav.sykdig.generated.types.AktivitetIkkeMulig
import no.nav.sykdig.generated.types.AnnenFraversArsak
import no.nav.sykdig.generated.types.AnnenFraversArsakGrunn
import no.nav.sykdig.generated.types.Arbeidsgiver
import no.nav.sykdig.generated.types.ArbeidsrelatertArsak
import no.nav.sykdig.generated.types.ArbeidsrelatertArsakType
import no.nav.sykdig.generated.types.Behandler
import no.nav.sykdig.generated.types.DiagnoseInput
import no.nav.sykdig.generated.types.DiagnoseSchema
import no.nav.sykdig.generated.types.Document
import no.nav.sykdig.generated.types.Gradert
import no.nav.sykdig.generated.types.HarArbeidsgiver
import no.nav.sykdig.generated.types.KontaktMedPasient
import no.nav.sykdig.generated.types.MedisinskArsakType
import no.nav.sykdig.generated.types.MedisinskVurdering
import no.nav.sykdig.generated.types.MeldingTilNAV
import no.nav.sykdig.generated.types.NasjonalOppgave
import no.nav.sykdig.generated.types.NasjonalSykmelding
import no.nav.sykdig.generated.types.Periode
import no.nav.tsm.core.common.*
import no.nav.tsm.core.utils.validateDiagnose
import no.nav.tsm.ktor.logger
import no.nav.tsm.modules.nasjonal.api.NasjonalOppgaveDataFetcher.Companion.securelog
import no.nav.tsm.modules.nasjonal.db.models.NasjonalManuellOppgaveDAO
import no.nav.tsm.modules.nasjonal.db.models.NasjonalSykmeldingDAO
import no.nav.tsm.modules.nasjonal.domain.PapirManuellOppgave
import no.nav.tsm.modules.nasjonal.domain.PapirSmRegistering
import no.nav.tsm.modules.nasjonal.domain.SmRegistreringManuell
import no.nav.tsm.modules.nasjonal.domain.Veileder
import tools.jackson.module.kotlin.jacksonMapperBuilder

private val log = logger()

fun mapToNasjonalOppgave(oppgave: NasjonalManuellOppgaveDAO): NasjonalOppgave {
    requireNotNull(oppgave.dokumentInfoId)
    return NasjonalOppgave(
        oppgaveId = oppgave.oppgaveId.toString(),
        nasjonalSykmelding = mapToNasjonalSykmelding(oppgave),
        documents =
            listOf(Document(tittel = "papirsykmelding", dokumentInfoId = oppgave.dokumentInfoId)),
    )
}

fun mapToNasjonalSykmelding(oppgave: NasjonalManuellOppgaveDAO): NasjonalSykmelding {
    return NasjonalSykmelding(
        sykmeldingId = oppgave.sykmeldingId,
        journalpostId = oppgave.journalpostId,
        fnr = oppgave.fnr,
        datoOpprettet = oppgave.datoOpprettet?.toString(),
        syketilfelleStartDato = oppgave.papirSmRegistrering.syketilfelleStartDato?.toString(),
        arbeidsgiver = mapToArbeidsgiver(oppgave),
        medisinskVurdering =
            mapToMedisinskVurdering(oppgave.papirSmRegistrering.medisinskVurdering),
        skjermesForPasient = oppgave.papirSmRegistrering.skjermesForPasient,
        perioder = oppgave.papirSmRegistrering.perioder?.map { mapToPerioder(it) } ?: emptyList(),
        meldingTilNAV = mapTilMeldingTilNAV(oppgave.papirSmRegistrering.meldingTilNAV),
        meldingTilArbeidsgiver = oppgave.papirSmRegistrering.meldingTilArbeidsgiver,
        kontaktMedPasient = mapToKontaktMedPasient(oppgave.papirSmRegistrering.kontaktMedPasient),
        behandletTidspunkt = oppgave.papirSmRegistrering.behandletTidspunkt,
        behandler = mapToBehandler(oppgave.papirSmRegistrering.behandler),
        harUtdypendeOpplysninger =
            !oppgave.papirSmRegistrering.utdypendeOpplysninger.isNullOrEmpty(),
    )
}

fun mapToArbeidsgiver(oppgave: NasjonalManuellOppgaveDAO): Arbeidsgiver {
    return Arbeidsgiver(
        navn = oppgave.papirSmRegistrering.arbeidsgiver?.navn,
        stillingsprosent = oppgave.papirSmRegistrering.arbeidsgiver?.stillingsprosent,
        yrkesbetegnelse = oppgave.papirSmRegistrering.arbeidsgiver?.yrkesbetegnelse,
        harArbeidsgiver = mapToHarArbeidsGiver(oppgave),
    )
}

fun mapToHarArbeidsGiver(oppgave: NasjonalManuellOppgaveDAO): HarArbeidsgiver? {
    return when (oppgave.papirSmRegistrering.arbeidsgiver?.harArbeidsgiver) {
        null -> null
        no.nav.tsm.core.common.HarArbeidsgiver.EN_ARBEIDSGIVER -> HarArbeidsgiver.EN_ARBEIDSGIVER
        no.nav.tsm.core.common.HarArbeidsgiver.FLERE_ARBEIDSGIVERE ->
            HarArbeidsgiver.FLERE_ARBEIDSGIVERE
        else -> HarArbeidsgiver.INGEN_ARBEIDSGIVER
    }
}

fun mapToMedisinskVurdering(
    medisinskVurdering: no.nav.tsm.core.common.MedisinskVurdering?
): MedisinskVurdering {
    return MedisinskVurdering(
        hovedDiagnose = medisinskVurdering?.hovedDiagnose?.let { mapToDiagnoseSchema(it) },
        biDiagnoser =
            medisinskVurdering?.biDiagnoser?.map { mapToDiagnoseSchema(it) } ?: emptyList(),
        svangerskap = medisinskVurdering?.svangerskap ?: false,
        yrkesskade = medisinskVurdering?.yrkesskade ?: false,
        yrkesskadeDato = medisinskVurdering?.yrkesskadeDato?.toString(),
        annenFraversArsak = mapToAnnenFraversArsak(medisinskVurdering?.annenFraversArsak),
    )
}

fun mapToDiagnoseSchema(diagnose: Diagnose): DiagnoseSchema {
    try {
        validateDiagnose(DiagnoseInput(system = diagnose.system, kode = diagnose.kode))
    } catch (e: Exception) {
        log.warn("Diagnose $diagnose is not valid, skipping mapping", e)
        return DiagnoseSchema(system = diagnose.system, null, null)
    }
    return DiagnoseSchema(system = diagnose.system, kode = diagnose.kode, tekst = diagnose.tekst)
}

fun mapToAnnenFraversArsak(
    annenFraversArsak: no.nav.tsm.core.common.AnnenFraversArsak?
): AnnenFraversArsak? {
    if (annenFraversArsak == null) return null

    return AnnenFraversArsak(
        beskrivelse = annenFraversArsak.beskrivelse,
        grunn =
            annenFraversArsak.grunn.mapNotNull {
                mapToAnnenFraversArsakGrunn(it)
            }, // Use mapNotNull to skip invalid mappings
    )
}

fun mapToAnnenFraversArsakGrunn(annenFraverGrunn: AnnenFraverGrunn): AnnenFraversArsakGrunn? {
    return when (annenFraverGrunn) {
        AnnenFraverGrunn.GODKJENT_HELSEINSTITUSJON ->
            AnnenFraversArsakGrunn.GODKJENT_HELSEINSTITUSJON
        AnnenFraverGrunn.BEHANDLING_FORHINDRER_ARBEID ->
            AnnenFraversArsakGrunn.BEHANDLING_FORHINDRER_ARBEID
        AnnenFraverGrunn.ARBEIDSRETTET_TILTAK -> AnnenFraversArsakGrunn.ARBEIDSRETTET_TILTAK
        AnnenFraverGrunn.MOTTAR_TILSKUDD_GRUNNET_HELSETILSTAND ->
            AnnenFraversArsakGrunn.MOTTAR_TILSKUDD_GRUNNET_HELSETILSTAND
        AnnenFraverGrunn.NODVENDIG_KONTROLLUNDENRSOKELSE ->
            AnnenFraversArsakGrunn.NODVENDIG_KONTROLLUNDENRSOKELSE
        AnnenFraverGrunn.SMITTEFARE -> AnnenFraversArsakGrunn.SMITTEFARE
        AnnenFraverGrunn.ABORT -> AnnenFraversArsakGrunn.ABORT
        AnnenFraverGrunn.UFOR_GRUNNET_BARNLOSHET -> AnnenFraversArsakGrunn.UFOR_GRUNNET_BARNLOSHET
        AnnenFraverGrunn.DONOR -> AnnenFraversArsakGrunn.DONOR
        AnnenFraverGrunn.BEHANDLING_STERILISERING -> AnnenFraversArsakGrunn.BEHANDLING_STERILISERING
    }
}

fun mapToPerioder(periode: no.nav.tsm.core.common.Periode): Periode {
    return Periode(
        fom = periode.fom,
        tom = periode.tom,
        aktivitetIkkeMulig = mapToAktivitetIkkeMulig(periode.aktivitetIkkeMulig),
        avventendeInnspillTilArbeidsgiver = periode.avventendeInnspillTilArbeidsgiver,
        behandlingsdager = periode.behandlingsdager,
        gradert = mapToGradert(periode.gradert),
        reisetilskudd = periode.reisetilskudd,
    )
}

fun mapToGradert(gradert: no.nav.tsm.core.common.Gradert?): Gradert? {
    if (gradert == null) return null

    return Gradert(grad = gradert.grad, reisetilskudd = gradert.reisetilskudd)
}

fun mapToAktivitetIkkeMulig(
    aktivitetIkkeMulig: no.nav.tsm.core.common.AktivitetIkkeMulig?
): AktivitetIkkeMulig? {
    if (aktivitetIkkeMulig == null) return null

    return AktivitetIkkeMulig(
        medisinskArsak = mapToMedisinskArsak(aktivitetIkkeMulig.medisinskArsak),
        arbeidsrelatertArsak = mapToArbeidsrelatertArsak(aktivitetIkkeMulig.arbeidsrelatertArsak),
    )
}

fun mapToMedisinskArsak(
    medisinskArsak: MedisinskArsak?
): no.nav.sykdig.generated.types.MedisinskArsak? {
    if (medisinskArsak == null) return null

    return no.nav.sykdig.generated.types.MedisinskArsak(
        beskrivelse = medisinskArsak.beskrivelse,
        arsak = medisinskArsak.arsak.map { mapToMedisinskArsakType(it) },
    )
}

fun mapToMedisinskArsakType(
    medisinskArsakType: no.nav.tsm.core.common.MedisinskArsakType
): MedisinskArsakType {
    return when (medisinskArsakType) {
        no.nav.tsm.core.common.MedisinskArsakType.TILSTAND_HINDRER_AKTIVITET ->
            MedisinskArsakType.TILSTAND_HINDRER_AKTIVITET
        no.nav.tsm.core.common.MedisinskArsakType.AKTIVITET_FORVERRER_TILSTAND ->
            MedisinskArsakType.AKTIVITET_FORVERRER_TILSTAND
        no.nav.tsm.core.common.MedisinskArsakType.AKTIVITET_FORHINDRER_BEDRING ->
            MedisinskArsakType.AKTIVITET_FORHINDRER_BEDRING
        no.nav.tsm.core.common.MedisinskArsakType.ANNET -> MedisinskArsakType.ANNET
    }
}

fun mapToArbeidsrelatertArsak(
    arbeidsrelatertArsak: no.nav.tsm.core.common.ArbeidsrelatertArsak?
): ArbeidsrelatertArsak? {
    if (arbeidsrelatertArsak == null) return null

    return ArbeidsrelatertArsak(
        beskrivelse = arbeidsrelatertArsak.beskrivelse,
        arsak = arbeidsrelatertArsak.arsak.map { mapToArbeidsrelatertArsakType(it) },
    )
}

fun mapToArbeidsrelatertArsakType(
    arbeidsrelatertArsakType: no.nav.tsm.core.common.ArbeidsrelatertArsakType
): ArbeidsrelatertArsakType {
    return when (arbeidsrelatertArsakType) {
        no.nav.tsm.core.common.ArbeidsrelatertArsakType.MANGLENDE_TILRETTELEGGING ->
            ArbeidsrelatertArsakType.MANGLENDE_TILRETTELEGGING
        no.nav.tsm.core.common.ArbeidsrelatertArsakType.ANNET -> ArbeidsrelatertArsakType.ANNET
    }
}

fun mapTilMeldingTilNAV(meldingTilNAV: no.nav.tsm.core.common.MeldingTilNAV?): MeldingTilNAV? {
    if (meldingTilNAV == null) return null

    return MeldingTilNAV(
        beskrivBistand = meldingTilNAV.beskrivBistand,
        bistandUmiddelbart = meldingTilNAV.bistandUmiddelbart,
    )
}

fun mapToKontaktMedPasient(
    kontaktMedPasient: no.nav.tsm.core.common.KontaktMedPasient?
): KontaktMedPasient? {
    if (kontaktMedPasient == null) return null

    return KontaktMedPasient(
        kontaktDato = kontaktMedPasient.kontaktDato?.toString(),
        begrunnelseIkkeKontakt = kontaktMedPasient.begrunnelseIkkeKontakt,
    )
}

fun mapToBehandler(behandler: no.nav.tsm.core.common.Behandler?): Behandler? {
    if (behandler == null) return null

    return Behandler(
        fornavn = behandler.fornavn,
        mellomnavn = behandler.mellomnavn,
        etternavn = behandler.etternavn,
        fnr = behandler.fnr,
        hpr = behandler.hpr,
        tlf = behandler.tlf,
    )
}

fun mapToUpdatedPapirSmRegistrering(
    existingOppgave: NasjonalManuellOppgaveDAO,
    smRegistreringManuell: SmRegistreringManuell?,
    utdypendeOpplysninger: Map<String, Map<String, SporsmalSvar>>?,
): PapirSmRegistering {
    val updatedPapirSmRegistrering =
        existingOppgave.papirSmRegistrering.copy(
            meldingTilArbeidsgiver =
                smRegistreringManuell?.meldingTilArbeidsgiver
                    ?: existingOppgave.papirSmRegistrering.meldingTilArbeidsgiver,
            medisinskVurdering =
                smRegistreringManuell?.medisinskVurdering
                    ?: existingOppgave.papirSmRegistrering.medisinskVurdering,
            meldingTilNAV =
                smRegistreringManuell?.meldingTilNAV
                    ?: existingOppgave.papirSmRegistrering.meldingTilNAV,
            arbeidsgiver =
                smRegistreringManuell?.arbeidsgiver
                    ?: existingOppgave.papirSmRegistrering.arbeidsgiver,
            kontaktMedPasient =
                smRegistreringManuell?.kontaktMedPasient
                    ?: existingOppgave.papirSmRegistrering.kontaktMedPasient,
            perioder =
                smRegistreringManuell?.perioder ?: existingOppgave.papirSmRegistrering.perioder,
            behandletTidspunkt =
                smRegistreringManuell?.behandletDato
                    ?: existingOppgave.papirSmRegistrering.behandletTidspunkt,
            syketilfelleStartDato =
                smRegistreringManuell?.syketilfelleStartDato
                    ?: existingOppgave.papirSmRegistrering.syketilfelleStartDato,
            behandler =
                smRegistreringManuell?.behandler ?: existingOppgave.papirSmRegistrering.behandler,
            skjermesForPasient =
                smRegistreringManuell?.skjermesForPasient
                    ?: existingOppgave.papirSmRegistrering.skjermesForPasient,
            utdypendeOpplysninger = utdypendeOpplysninger,
        )

    securelog.info(
        "Updated papirSmRegistrering: $updatedPapirSmRegistrering to be saved in syk-dig-backend db nasjonal_manuellOppgave"
    )
    return updatedPapirSmRegistrering
}

fun mapToDaoOppgave(
    papirManuellOppgave: PapirManuellOppgave,
    existingId: UUID?,
    ferdigstilt: Boolean = false,
): NasjonalManuellOppgaveDAO {
    securelog.info("Mapper til DAO: $papirManuellOppgave")

    val papirSmRegistering = papirManuellOppgave.papirSmRegistering

    return NasjonalManuellOppgaveDAO(
        id = existingId,
        sykmeldingId = papirManuellOppgave.sykmeldingId,
        journalpostId = papirSmRegistering.journalpostId,
        fnr = papirManuellOppgave.fnr,
        aktorId = papirSmRegistering.aktorId,
        dokumentInfoId = papirSmRegistering.dokumentInfoId,
        datoOpprettet = papirSmRegistering.datoOpprettet,
        oppgaveId = papirManuellOppgave.oppgaveid,
        ferdigstilt = ferdigstilt,
        papirSmRegistrering = papirSmRegistering,
        utfall = null,
        ferdigstiltAv = null,
        datoFerdigstilt = null,
        avvisningsgrunn = null,
    )
}

fun mapFromDao(nasjonalManuellOppgaveDAO: NasjonalManuellOppgaveDAO): PapirManuellOppgave {
    val papirSmRegistering = nasjonalManuellOppgaveDAO.papirSmRegistrering

    requireNotNull(nasjonalManuellOppgaveDAO.oppgaveId)
    requireNotNull(nasjonalManuellOppgaveDAO.dokumentInfoId)
    return PapirManuellOppgave(
        sykmeldingId = nasjonalManuellOppgaveDAO.sykmeldingId,
        fnr = nasjonalManuellOppgaveDAO.fnr,
        oppgaveid = nasjonalManuellOppgaveDAO.oppgaveId,
        papirSmRegistering = papirSmRegistering,
        pdfPapirSykmelding = byteArrayOf(),
        documents =
            listOf(
                no.nav.tsm.modules.nasjonal.domain.Document(
                    dokumentInfoId = nasjonalManuellOppgaveDAO.dokumentInfoId,
                    tittel = "papirsykmelding",
                )
            ),
    )
}

fun mapToDaoSykmelding(
    receivedSykmelding: ReceivedSykmelding,
    veileder: Veileder,
    datoFerdigstilt: OffsetDateTime? = OffsetDateTime.now(ZoneOffset.UTC),
    timestamp: OffsetDateTime = OffsetDateTime.now(ZoneOffset.UTC),
): NasjonalSykmeldingDAO {
    val mapper = jacksonMapperBuilder().build()

    val nasjonalManuellOppgaveDAO =
        NasjonalSykmeldingDAO(
            sykmeldingId = receivedSykmelding.sykmelding.id,
            sykmelding =
                Sykmelding(
                    id = receivedSykmelding.sykmelding.id,
                    msgId = receivedSykmelding.sykmelding.msgId,
                    pasientAktoerId = receivedSykmelding.sykmelding.pasientAktoerId,
                    medisinskVurdering = receivedSykmelding.sykmelding.medisinskVurdering,
                    skjermesForPasient = receivedSykmelding.sykmelding.skjermesForPasient,
                    arbeidsgiver = receivedSykmelding.sykmelding.arbeidsgiver,
                    perioder = receivedSykmelding.sykmelding.perioder,
                    prognose = receivedSykmelding.sykmelding.prognose,
                    utdypendeOpplysninger = receivedSykmelding.sykmelding.utdypendeOpplysninger,
                    tiltakArbeidsplassen = receivedSykmelding.sykmelding.tiltakArbeidsplassen,
                    tiltakNAV = receivedSykmelding.sykmelding.tiltakNAV,
                    andreTiltak = receivedSykmelding.sykmelding.andreTiltak,
                    meldingTilNAV = receivedSykmelding.sykmelding.meldingTilNAV,
                    meldingTilArbeidsgiver = receivedSykmelding.sykmelding.meldingTilArbeidsgiver,
                    kontaktMedPasient = receivedSykmelding.sykmelding.kontaktMedPasient,
                    behandletTidspunkt = receivedSykmelding.sykmelding.behandletTidspunkt,
                    behandler = receivedSykmelding.sykmelding.behandler,
                    avsenderSystem = receivedSykmelding.sykmelding.avsenderSystem,
                    syketilfelleStartDato = receivedSykmelding.sykmelding.syketilfelleStartDato,
                    signaturDato = receivedSykmelding.sykmelding.signaturDato,
                    navnFastlege = receivedSykmelding.sykmelding.navnFastlege,
                ),
            timestamp = timestamp,
            ferdigstiltAv = veileder.veilederIdent,
            datoFerdigstilt = datoFerdigstilt,
        )
    return nasjonalManuellOppgaveDAO
}
