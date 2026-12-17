package no.nav.tsm.modules.nasjonal.services

import io.opentelemetry.instrumentation.annotations.WithSpan
import net.logstash.logback.argument.StructuredArguments
import net.logstash.logback.argument.StructuredArguments.kv
import no.nav.sykdig.generated.types.LagreNasjonalOppgaveStatus
import no.nav.sykdig.generated.types.LagreNasjonalOppgaveStatusEnum
import no.nav.sykdig.generated.types.LagreOppgaveResult
import no.nav.tsm.core.auth.currentUser
import no.nav.tsm.core.exceptions.ClientException
import no.nav.tsm.core.exceptions.NoOppgaveException
import no.nav.tsm.core.metrics.MetricRegister
import no.nav.tsm.core.utils.AuditLogger
import no.nav.tsm.core.utils.applog
import no.nav.tsm.core.utils.auditlog
import no.nav.tsm.core.utils.getLoggingMeta
import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.core.utils.securelog
import no.nav.tsm.modules.gosys.GosysService
import no.nav.tsm.modules.nasjonal.db.models.Utfall
import no.nav.tsm.modules.nasjonal.domain.*
import no.nav.tsm.modules.saf.PdfLoadingState
import no.nav.tsm.modules.saf.SafClient

class NasjonalOppgaveService(
    private val safClient: SafClient,
    private val nasjonalFerdigstillingService: NasjonalFerdigstillingService,
    private val metricRegister: MetricRegister,
    private val gosysService: GosysService,
    private val nasjonalDbService: NasjonalDbService,
) {
    val log = applog()
    val securelog = securelog()
    val auditLogger = auditlog()

    val logger = applog()

    suspend fun behandleNasjonalOppgaveFraKafka(papirSmRegistering: PapirSmRegistering) {
        val loggingMeta = getLoggingMeta(papirSmRegistering.sykmeldingId, papirSmRegistering)
        logger.info(
            "Behandler manuell papirsykmelding fra kafka for sykmeldingId: {}",
            StructuredArguments.fields(loggingMeta),
        )
        metricRegister.incoming_message_counter.increment()

        val eksisterendeOppgave =
            nasjonalDbService.getOppgaveBySykmeldingId(papirSmRegistering.sykmeldingId)
        if (eksisterendeOppgave != null) {
            logger.warn(
                "Papirsykmelding med sykmeldingId {} er allerede lagret i databasen. Ingen ny oppgave opprettes.",
                papirSmRegistering.sykmeldingId,
            )
            return
        }
        try {
            val oppgave = gosysService.opprettNasjonalOppgave(papirSmRegistering)
            nasjonalDbService.saveOppgave(papirSmRegistering.toPapirManuellOppgave(oppgave.id))
            logger.info(
                "Manuell papirsykmeldingoppgave lagret i databasen med oppgaveId: {}, {}",
                StructuredArguments.keyValue("oppgaveId", oppgave.id),
                StructuredArguments.fields(loggingMeta),
            )
            metricRegister.message_stored_in_db_counter.increment()
        } catch (ex: Exception) {
            logger.error(
                "Feil ved oppretting av nasjonal oppgave for sykmeldingId: {}. Feilmelding: {}",
                papirSmRegistering.sykmeldingId,
                ex.message,
                ex,
            )
            throw ex
        }
    }

    suspend fun korrigerSykmeldingMedOppgaveId(
        oppgaveId: String,
        navEnhet: String,
        callId: String,
        papirSykmelding: SmRegistreringManuell,
    ): LagreOppgaveResult {
        val oppgave =
            nasjonalDbService.getOppgaveByOppgaveId(oppgaveId)
                ?: throw NoOppgaveException(
                    "Fant ikke oppgave som skal korrigeres, oppgaveId: $oppgaveId"
                )
        log.info("Forsøker å korrigere sykmelding med oppgaveId $oppgaveId")
        return nasjonalFerdigstillingService.validerOgFerdigstillNasjonalSykmelding(
            papirSykmelding,
            navEnhet,
            callId,
            oppgave,
            oppgave.oppgaveId.toString(),
            LagreNasjonalOppgaveStatusEnum.OPPDATERT,
        )
    }

    suspend fun sendOppgave(
        papirSykmelding: SmRegistreringManuell,
        navEnhet: String,
        callId: String,
        oppgaveId: String,
    ): LagreOppgaveResult {
        securelog.info(
            "sender papirsykmelding med oppgaveId $oppgaveId {}",
            kv("smregistreringManuell", jsonMapper.writeValueAsString(papirSykmelding)),
        )
        val oppgave =
            nasjonalDbService.getOppgaveByOppgaveId(oppgaveId)
                ?: throw NoOppgaveException(
                    "Fant ikke oppgave som skal sendes, oppgaveId: $oppgaveId"
                )

        if (oppgave.ferdigstilt) {
            log.info("Oppgave med id $oppgaveId er allerede ferdigstilt")
            throw ClientException("Oppgave med id $oppgaveId er allerede ferdigstilt")
        }
        log.info(
            "Forsøker å sende inn papirsykmelding med sykmeldingId ${oppgave.sykmeldingId} oppgaveId ${oppgave.oppgaveId}"
        )
        return nasjonalFerdigstillingService.validerOgFerdigstillNasjonalSykmelding(
            papirSykmelding,
            navEnhet,
            callId,
            oppgave,
            oppgaveId,
            LagreNasjonalOppgaveStatusEnum.FERDIGSTILT,
        )
    }

    suspend fun avvisOppgave(
        oppgaveId: String,
        avvisningsgrunn: String?,
        navEnhet: String,
    ): LagreNasjonalOppgaveStatus {
        val lokalOppgave = nasjonalDbService.getOppgaveByOppgaveId(oppgaveId)
        if (lokalOppgave == null) {
            log.info("Fant ikke oppgave som skulle avvises: $oppgaveId")
            throw NoOppgaveException("Fant ikke oppgave som skulle avvises: $oppgaveId")
        }
        if (lokalOppgave.ferdigstilt) {
            log.info("Oppgave med id $oppgaveId er allerede ferdigstilt")
            throw ClientException("Oppgave med id $oppgaveId er allerede ferdigstilt")
        }
        log.info("Avviser oppgave med oppgaveId: $oppgaveId. Avvisningsgrunn: $avvisningsgrunn")
        val veilederIdent = currentUser().navIdent
        nasjonalFerdigstillingService.ferdigstillNasjonalAvvistOppgave(
            lokalOppgave,
            oppgaveId.toInt(),
            navEnhet,
            avvisningsgrunn,
            veilederIdent,
        )

        nasjonalDbService.updateOppgave(
            lokalOppgave.sykmeldingId,
            utfall = Utfall.AVVIST.toString(),
            ferdigstiltAv = veilederIdent,
            avvisningsgrunn = avvisningsgrunn,
            null,
            null,
        )
        auditLogger.info(
            AuditLogger()
                .createcCefMessage(
                    fnr = lokalOppgave.fnr,
                    operation = AuditLogger.Operation.WRITE,
                    requestPath = "/api/v1/oppgave/$oppgaveId/avvis",
                    permit = AuditLogger.Permit.PERMIT,
                    navEmail = currentUser().username,
                )
        )

        log.info("Har avvist oppgave med oppgaveId $oppgaveId")
        return LagreNasjonalOppgaveStatus(
            oppgaveId = oppgaveId,
            status = LagreNasjonalOppgaveStatusEnum.AVVIST,
        )
    }

    @WithSpan
    suspend fun getRegisterPdf(oppgaveId: String, dokumentInfoId: String): PdfLoadingState {
        val oppgave = nasjonalDbService.getOppgaveByOppgaveId(oppgaveId)
        requireNotNull(oppgave)
        return safClient.getPdfFraSaf(oppgave.journalpostId, dokumentInfoId, oppgave.sykmeldingId)
    }

    suspend fun oppgaveTilGosys(oppgaveId: String, navEnhet: String) {
        val eksisterendeOppgave = nasjonalDbService.getOppgaveByOppgaveId(oppgaveId)
        requireNotNull(eksisterendeOppgave)
        val navIdent = currentUser().navIdent
        val loggingMeta = getLoggingMeta(eksisterendeOppgave.sykmeldingId, eksisterendeOppgave)
        nasjonalFerdigstillingService.ferdigstillOgSendOppgaveTilGosys(
            oppgaveId,
            navEnhet,
            eksisterendeOppgave,
        )
        nasjonalDbService.updateOppgave(
            eksisterendeOppgave.sykmeldingId,
            Utfall.SENDT_TIL_GOSYS.toString(),
            navIdent,
            null,
            null,
            null,
        )

        log.info(
            "Ferdig å sende oppgave med id $oppgaveId til Gosys {}",
            StructuredArguments.fields(loggingMeta),
        )
        metricRegister.sendtTilGosysNasjonal.increment()
    }
}
