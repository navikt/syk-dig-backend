package no.nav.tsm.modules.utenlandsk.mapping

import java.time.LocalDateTime
import no.nav.tsm.core.common.ReceivedSykmelding
import no.nav.tsm.core.common.Status
import no.nav.tsm.core.common.UtenlandskSykmelding
import no.nav.tsm.core.common.ValidationResult
import no.nav.tsm.core.utils.createMarshaller
import no.nav.tsm.core.utils.extractHelseOpplysningerArbeidsuforhet
import no.nav.tsm.core.utils.toString
import no.nav.tsm.modules.pdl.Person
import no.nav.tsm.modules.utenlandsk.domain.FerdistilltRegisterOppgaveValues

fun mapToReceivedSykmelding(
    ferdigstillteRegisterOppgaveValues: FerdistilltRegisterOppgaveValues,
    sykmeldt: Person,
    sykmeldingId: String,
    journalpostId: String,
    opprettet: LocalDateTime,
): ReceivedSykmelding {
    val fellesformat =
        mapToFellesformat(
            validatedValues = ferdigstillteRegisterOppgaveValues,
            person = sykmeldt,
            sykmeldingId = sykmeldingId,
            datoOpprettet = opprettet,
            journalpostId = journalpostId,
        )

    val sykmelding =
        extractHelseOpplysningerArbeidsuforhet(fellesformat)
            .toSykmelding(
                sykmeldingId = sykmeldingId,
                pasientAktoerId = sykmeldt.aktorId,
                msgId = sykmeldingId,
                signaturDato = opprettet,
            )

    return ReceivedSykmelding(
        sykmelding = sykmelding,
        personNrPasient = sykmeldt.fnr,
        tlfPasient = null,
        // Denne skal være blank siden vi ikke har fnr for lege, men feltet er påkrevd i formatet
        personNrLege = "",
        navLogId = sykmeldingId,
        msgId = sykmeldingId,
        legekontorOrgNr = null,
        // Denne skal være blank siden vi ikkje har noe org name på legekontoret, men feltet er
        // påkrevd i formatet
        legekontorOrgName = "",
        legekontorHerId = null,
        legekontorReshId = null,
        mottattDato = opprettet,
        rulesetVersion = null,
        fellesformat = createMarshaller().toString(fellesformat),
        tssid = null,
        merknader = null,
        partnerreferanse = null,
        legeHelsepersonellkategori = null,
        legeHprNr = null,
        vedlegg = null,
        utenlandskSykmelding =
            UtenlandskSykmelding(
                ferdigstillteRegisterOppgaveValues.skrevetLand,
                ferdigstillteRegisterOppgaveValues.folkeRegistertAdresseErBrakkeEllerTilsvarende
                    ?: false,
                erAdresseUtland = ferdigstillteRegisterOppgaveValues.erAdresseUtland ?: false,
            ),
        validationResult = ValidationResult(status = Status.OK, ruleHits = emptyList()),
    )
}
