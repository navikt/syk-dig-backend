package no.nav.tsm.modules.utenlandsk.kafka

import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import no.nav.tsm.core.metrics.MetricRegister
import no.nav.tsm.ktor.logger
import no.nav.tsm.ktor.nais.RuntimeCluster
import no.nav.tsm.modules.gosys.OppgaveClient
import no.nav.tsm.modules.gosys.domain.GetOppgaveResponse
import no.nav.tsm.modules.gosys.domain.OppdaterOppgaveRequest
import no.nav.tsm.modules.saf.SafJournalpostService
import no.nav.tsm.modules.saf.domain.DokumentMedTittel
import no.nav.tsm.modules.utenlandsk.db.OppgaveRepository
import no.nav.tsm.modules.utenlandsk.mapping.toOppgaveDbModel

const val NAV_OPPFOLGNING_UTLAND = "0393"

class MottaOppgaverFraKafka(
    private val cluster: RuntimeCluster,
    private val oppgaveRepository: OppgaveRepository,
    private val metricRegister: MetricRegister,
    private val oppgaveClient: OppgaveClient,
    private val safJournalpostService: SafJournalpostService,
) {
    private val logger = logger()

    suspend fun behandleOppgave(oppgaveKafkaAivenRecord: OppgaveKafkaAivenRecord) {
        val sykmeldingId = UUID.randomUUID().toString()
        val oppgaveId = oppgaveKafkaAivenRecord.oppgave.oppgaveId
        val oppgave =
            oppgaveClient.getOppgaveM2m(
                oppgaveId = oppgaveKafkaAivenRecord.oppgave.oppgaveId.toString(),
                sykmeldingId = sykmeldingId,
            )
        if (
            (oppgave.gjelderUtenlandskSykmeldingFraRina() ||
                oppgave.gjelderUtenlandskSykmeldingFraNAVNO()) &&
                !oppgave.journalpostId.isNullOrEmpty()
        ) {
            logger.info(
                "Utenlandsk sykmelding: OppgaveId $oppgaveId, journalpostId ${oppgave.journalpostId}"
            )
            if (oppgave.erTildeltNavOppfolgningUtland() || cluster == RuntimeCluster.DEV) {
                val dokumenter =
                    safJournalpostService.getDokumenterM2m(
                        journalpostId = oppgave.journalpostId,
                        sykmeldingId = sykmeldingId,
                        source = setSource(oppgave),
                    )
                if (dokumenter != null) {
                    oppgaveClient.oppdaterOppgaveM2m(
                        OppdaterOppgaveRequest(
                            id = oppgaveId.toInt(),
                            behandlesAvApplikasjon = "SMD",
                            versjon = oppgave.versjon,
                        ),
                        sykmeldingId,
                    )
                    val digitaliseringsoppgave =
                        DigitaliseringsoppgaveScanning(
                            oppgaveId = oppgaveId.toString(),
                            fnr = oppgaveKafkaAivenRecord.oppgave.bruker!!.ident,
                            journalpostId = oppgave.journalpostId,
                            dokumentInfoId = dokumenter.first().dokumentInfoId,
                            type = "UTLAND",
                            dokumenter = dokumenter,
                            source = setSource(oppgave),
                        )

                    lagre(digitaliseringsoppgave, sykmeldingId)
                } else {
                    logger.warn("Oppgaven $oppgaveId har ikke dokumenter, hopper over")
                }
            } else {
                logger.warn(
                    "Oppgaven $oppgaveId, journalpostId ${oppgave.journalpostId} er ikke tildelt $NAV_OPPFOLGNING_UTLAND men ${oppgave.tildeltEnhetsnr}"
                )
            }
        }
    }

    suspend fun lagre(
        digitaliseringsoppgave: DigitaliseringsoppgaveScanning,
        sykmeldingId: String,
    ) {
        val opprettet = OffsetDateTime.now(ZoneOffset.UTC)
        oppgaveRepository.lagreOppgave(
            toOppgaveDbModel(digitaliseringsoppgave, opprettet, sykmeldingId)
        )
        metricRegister.mottatOppgave.increment()
    }

    private fun GetOppgaveResponse.gjelderUtenlandskSykmeldingFraRina(): Boolean {
        return ferdigstiltTidspunkt.isNullOrEmpty() &&
            behandlesAvApplikasjon == null &&
            tema == "SYM" &&
            behandlingstype == "ae0106" &&
            behandlingstema.isNullOrEmpty() &&
            oppgavetype == "JFR" &&
            metadata?.get("RINA_SAKID") != null
    }

    private fun GetOppgaveResponse.gjelderUtenlandskSykmeldingFraNAVNO(): Boolean {
        return ferdigstiltTidspunkt.isNullOrEmpty() &&
            behandlesAvApplikasjon == null &&
            tema == "SYK" &&
            behandlingstype == "ae0106" &&
            behandlingstema.isNullOrEmpty() &&
            oppgavetype == "JFR"
    }

    private fun setSource(oppgave: GetOppgaveResponse): String {
        return if (oppgave.gjelderUtenlandskSykmeldingFraRina()) {
            "rina"
        } else if (oppgave.gjelderUtenlandskSykmeldingFraNAVNO()) {
            "navno"
        } else {
            throw RuntimeException("Ukjent type kilde")
        }
    }

    private fun GetOppgaveResponse.erTildeltNavOppfolgningUtland() =
        tildeltEnhetsnr == NAV_OPPFOLGNING_UTLAND
}

data class DigitaliseringsoppgaveScanning(
    val oppgaveId: String,
    val fnr: String,
    val journalpostId: String,
    val dokumentInfoId: String?,
    val dokumenter: List<DokumentMedTittel>,
    val type: String,
    val source: String = "scanning",
)
