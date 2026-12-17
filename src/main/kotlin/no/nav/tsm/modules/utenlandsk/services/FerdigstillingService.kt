package no.nav.tsm.modules.utenlandsk.services

import no.nav.tsm.core.common.ReceivedSykmelding
import no.nav.tsm.core.kafka.SykmeldingProducer
import no.nav.tsm.core.utils.applog
import no.nav.tsm.core.utils.createTitle
import no.nav.tsm.core.utils.createTitleNavNo
import no.nav.tsm.core.utils.createTitleRina
import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.core.utils.securelog
import no.nav.tsm.modules.dokarkiv.DocumentService
import no.nav.tsm.modules.dokarkiv.DokarkivClient
import no.nav.tsm.modules.gosys.OppgaveClient
import no.nav.tsm.modules.pdl.Person
import no.nav.tsm.modules.pdl.toFormattedNameString
import no.nav.tsm.modules.saf.SafJournalpostGraphQlClient
import no.nav.tsm.modules.utenlandsk.domain.FerdistilltRegisterOppgaveValues
import no.nav.tsm.modules.utenlandsk.domain.OppgaveDbModel
import no.nav.tsm.modules.utenlandsk.mapping.mapToReceivedSykmelding

class FerdigstillingService(
    private val safJournalpostGraphQlClient: SafJournalpostGraphQlClient,
    private val dokarkivClient: DokarkivClient,
    private val oppgaveClient: OppgaveClient,
    private val sykmeldingOKProducer: SykmeldingProducer,
    private val dokumentService: DocumentService,
) {
    val log = applog()
    val securelog = securelog()

    suspend fun ferdigstillUtenlandskOppgave(
        enhet: String,
        oppgave: OppgaveDbModel,
        sykmeldt: Person,
        validatedValues: FerdistilltRegisterOppgaveValues,
    ) {
        requireNotNull(oppgave.dokumentInfoId) {
            "DokumentInfoId må være satt for å kunne ferdigstille oppgave"
        }
        val receivedSykmelding =
            mapToReceivedSykmelding(
                ferdigstillteRegisterOppgaveValues = validatedValues,
                sykmeldt = sykmeldt,
                sykmeldingId = oppgave.sykmeldingId.toString(),
                journalpostId = oppgave.journalpostId,
                opprettet = oppgave.opprettet.toLocalDateTime(),
            )
        val journalpost = safJournalpostGraphQlClient.getJournalpost(oppgave.journalpostId)

        securelog.info(
            "journalpostid ${oppgave.journalpostId} ble hentet: ${jsonMapper.writeValueAsString(journalpost)}"
        )
        if (safJournalpostGraphQlClient.erFerdigstilt(journalpost)) {
            log.info(
                "Journalpost med id ${oppgave.journalpostId} er allerede ferdigstilt, sykmeldingId ${oppgave.sykmeldingId}"
            )
            updateUtenlandskDocumentTitle(oppgave, receivedSykmelding, isAvvist = true)
        } else {
            dokarkivClient.oppdaterOgFerdigstillUtenlandskJournalpost(
                landAlpha3 = validatedValues.skrevetLand,
                fnr = sykmeldt.fnr,
                enhet = enhet,
                dokumentinfoId = oppgave.dokumentInfoId,
                journalpostId = oppgave.journalpostId,
                sykmeldingId = oppgave.sykmeldingId.toString(),
                perioder = receivedSykmelding.sykmelding.perioder,
                source = oppgave.source,
                avvisningsGrunn = null,
                sykmeldtNavn = sykmeldt.navn.toFormattedNameString(),
                journalPost = journalpost,
            )
        }

        oppgaveClient.ferdigstillOppgave(
            oppgaveId = oppgave.oppgaveId,
            sykmeldingId = oppgave.sykmeldingId.toString(),
            endretAvEnhetsnr = enhet,
        )
        updateUtenlandskDocumentTitle(oppgave, receivedSykmelding)

        try {
            sykmeldingOKProducer.send(receivedSykmelding)
        } catch (exception: Exception) {
            log.error(
                "failed to send sykmelding to kafka result for sykmelding {}",
                receivedSykmelding.sykmelding.id,
            )
            throw exception
        }
    }

    private suspend fun updateUtenlandskDocumentTitle(
        oppgave: OppgaveDbModel,
        receivedSykmelding: ReceivedSykmelding,
        isAvvist: Boolean = false,
    ) {
        securelog.info(
            "documents: ${oppgave.dokumenter.map { it.tittel }} source: ${oppgave.source} sykmeldingId: ${receivedSykmelding.sykmelding.id} "
        )

        val dokument =
            when {
                isAvvist ->
                    oppgave.dokumenter.firstOrNull { it.tittel.lowercase().startsWith("avvist") }
                else -> oppgave.dokumenter.firstOrNull()
            }

        if (dokument != null) {
            log.info("found ${if (isAvvist) "avvist " else ""}document, updating title")
            val tittel =
                when (oppgave.source) {
                    "rina" ->
                        createTitleRina(
                            perioder = receivedSykmelding.sykmelding.perioder,
                            avvisningsGrunn = oppgave.avvisingsgrunn,
                        )
                    "navno" ->
                        createTitleNavNo(
                            perioder = receivedSykmelding.sykmelding.perioder,
                            avvisningsGrunn = oppgave.avvisingsgrunn,
                        )
                    else ->
                        createTitle(
                            perioder = receivedSykmelding.sykmelding.perioder,
                            avvisningsGrunn = oppgave.avvisingsgrunn,
                        )
                }
            dokumentService.updateDocumentTitle(
                oppgaveId = oppgave.oppgaveId,
                dokumentInfoId = dokument.dokumentInfoId,
                tittel = tittel,
            )
        }
    }

    suspend fun ferdigstillUtenlandskAvvistJournalpost(
        enhet: String,
        oppgave: OppgaveDbModel,
        sykmeldt: Person,
        avvisningsGrunn: String?,
    ) {
        requireNotNull(oppgave.dokumentInfoId) {
            "DokumentInfoId må være satt for å kunne ferdigstille oppgave"
        }
        val journalpost = safJournalpostGraphQlClient.getJournalpost(oppgave.journalpostId)
        securelog.info(
            "journalpostid ${oppgave.journalpostId} ble hentet: ${jsonMapper.writeValueAsString(journalpost)}"
        )

        if (safJournalpostGraphQlClient.erFerdigstilt(journalpost)) {
            log.info(
                "Journalpost med id ${oppgave.journalpostId} er allerede ferdigstilt, sykmeldingId ${oppgave.sykmeldingId}"
            )
        } else {
            dokarkivClient.oppdaterOgFerdigstillUtenlandskJournalpost(
                landAlpha3 = null,
                fnr = sykmeldt.fnr,
                enhet = enhet,
                dokumentinfoId = oppgave.dokumentInfoId,
                journalpostId = oppgave.journalpostId,
                sykmeldingId = oppgave.sykmeldingId.toString(),
                perioder = null,
                source = oppgave.source,
                avvisningsGrunn = avvisningsGrunn,
                sykmeldtNavn = sykmeldt.navn.toFormattedNameString(),
                journalPost = journalpost,
            )
        }
    }

    suspend fun sendUpdatedSykmelding(
        oppgave: OppgaveDbModel,
        sykmeldt: Person,
        values: FerdistilltRegisterOppgaveValues,
    ) {
        val receivedSykmelding =
            mapToReceivedSykmelding(
                ferdigstillteRegisterOppgaveValues = values,
                sykmeldt = sykmeldt,
                sykmeldingId = oppgave.sykmeldingId.toString(),
                journalpostId = oppgave.journalpostId,
                opprettet = oppgave.opprettet.toLocalDateTime(),
            )

        sykmeldingOKProducer.send(receivedSykmelding)
        log.info("sendt oppdatert sykmelding med id ${receivedSykmelding.sykmelding.id}")
        updateUtenlandskDocumentTitle(oppgave, receivedSykmelding)
    }
}
