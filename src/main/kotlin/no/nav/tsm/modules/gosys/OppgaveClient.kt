package no.nav.tsm.modules.gosys

import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.http.encodeURLPathPart
import java.time.LocalDate
import java.util.UUID
import net.logstash.logback.argument.StructuredArguments
import no.nav.tsm.core.exceptions.IkkeTilgangException
import no.nav.tsm.core.exceptions.NoOppgaveException
import no.nav.tsm.core.http.DownstreamClient
import no.nav.tsm.core.http.DownstreamException
import no.nav.tsm.core.utils.LoggingMeta
import no.nav.tsm.core.utils.applog
import no.nav.tsm.modules.gosys.domain.*
import no.nav.tsm.modules.nasjonal.domain.FerdigstillRegistrering
import no.nav.tsm.modules.saf.graphql.SafJournalpost
import no.nav.tsm.modules.saf.graphql.TEMA_SYKMELDING
import no.nav.tsm.modules.utenlandsk.services.getFristForFerdigstillingAvOppgave

class OppgaveClient(private val obo: DownstreamClient, private val m2m: DownstreamClient) {
    private val log = applog()

    private suspend fun DownstreamClient.oppgaveRequest(
        method: HttpMethod,
        correlationId: String,
        oppgaveId: String? = null,
        configure: HttpRequestBuilder.() -> Unit = {},
    ): HttpResponse {
        val path = oppgaveId?.let { "/${it.encodeURLPathPart()}" }.orEmpty()
        try {
            return request(method, path) {
                header("X-Correlation-ID", correlationId)
                configure()
            }
        } catch (e: DownstreamException) {
            if (e.accessDenied) throw IkkeTilgangException("Ikke tilgang til oppgave")
            log.error("Oppgave $method feilet med ${e.status}, correlationId $correlationId")
            throw e
        }
    }

    private suspend inline fun <reified T> HttpResponse.oppgave(): T {
        if (status == HttpStatusCode.NoContent || contentLength() == 0L) {
            throw NoOppgaveException("Fant ikke oppgave")
        }
        return body()
    }

    suspend fun getOppgaveM2m(oppgaveId: String, sykmeldingId: String): GetOppgaveResponse =
        m2m.oppgaveRequest(HttpMethod.Get, sykmeldingId, oppgaveId).oppgave()

    suspend fun getOppgave(oppgaveId: String, sykmeldingId: String): GetOppgaveResponse =
        obo.oppgaveRequest(HttpMethod.Get, sykmeldingId, oppgaveId).oppgave()

    suspend fun getNasjonalOppgave(
        oppgaveId: String,
        sykmeldingId: String,
    ): NasjonalOppgaveResponse =
        m2m.oppgaveRequest(HttpMethod.Get, sykmeldingId, oppgaveId).oppgave()

    suspend fun getOppgaver(
        journalpostId: String,
        journalpost: SafJournalpost,
    ): List<AllOppgaveResponse> {
        if (journalpost.bruker == null) {
            throw NoOppgaveException(
                "Ingen oppgaver på journalpostId $journalpostId fordi bruker er null"
            )
        }
        val response =
            obo.oppgaveRequest(HttpMethod.Get, UUID.randomUUID().toString()) {
                    parameter("journalpostId", journalpostId)
                    parameter("statuskategori", "AAPEN")
                }
                .oppgave<AllOppgaveResponses>()
        response.oppgaver
            .filter { oppgave -> AllOppgaveType.entries.none { it.name == oppgave.oppgavetype } }
            .forEach { log.warn("Ugyldig oppgaveType mottatt: ${it.oppgavetype}") }
        return response.oppgaver
    }

    suspend fun ferdigstillOppgave(
        oppgaveId: String,
        sykmeldingId: String,
        endretAvEnhetsnr: String?,
    ) {
        val oppgave = getOppgave(oppgaveId, sykmeldingId)
        if (
            oppgave.status == OppgaveStatus.FERDIGSTILT ||
                oppgave.status == OppgaveStatus.FEILREGISTRERT
        ) {
            log.info("Oppgave med id $oppgaveId er allerede ferdigstilt")
            return
        }
        ferdigstillOppgave(oppgaveId.toInt(), sykmeldingId, oppgave.versjon, endretAvEnhetsnr)
    }

    suspend fun ferdigstillNasjonalOppgave(
        oppgaveId: String,
        sykmeldingId: String,
        ferdigstillRegistrering: FerdigstillRegistrering,
        loggingMeta: LoggingMeta,
        beskrivelse: String?,
        endretAvEnhetsnr: String?,
    ) {
        val oppgave = getNasjonalOppgave(oppgaveId, sykmeldingId)
        if (
            oppgave.status == OppgaveStatus.FERDIGSTILT.name ||
                oppgave.status == OppgaveStatus.FEILREGISTRERT.name
        ) {
            log.info("Oppgave med id $oppgaveId er allerede ferdigstilt")
            return
        }
        val body =
            PatchFerdigstillNasjonalOppgaveRequest(
                id = oppgaveId.toInt(),
                versjon =
                    checkNotNull(oppgave.versjon) { "Fant ikke versjon for oppgave ${oppgave.id}" },
                status = OppgaveStatus.FERDIGSTILT,
                tilordnetRessurs = ferdigstillRegistrering.veileder.veilederIdent,
                tildeltEnhetsnr = ferdigstillRegistrering.navEnhet,
                mappeId = null,
                beskrivelse = beskrivelse?.takeIf { it.isNotBlank() } ?: oppgave.beskrivelse,
                endretAvEnhetsnr = endretAvEnhetsnr,
            )
        m2m.oppgaveRequest(HttpMethod.Patch, sykmeldingId, oppgaveId) { setBody(body) }
        log.info(
            "Ferdigstilt nasjonal oppgave $oppgaveId {}",
            StructuredArguments.fields(loggingMeta),
        )
    }

    suspend fun ferdigstillJournalføringsoppgave(
        oppgaveId: Int,
        oppgaveVersjon: Int,
        journalpostId: String,
        endretAvEnhetsnr: String?,
    ) {
        ferdigstillOppgave(
            oppgaveId,
            UUID.randomUUID().toString(),
            oppgaveVersjon,
            endretAvEnhetsnr,
        )
        log.info("Ferdigstilt journalføringsoppgave $oppgaveId for journalpostId $journalpostId")
    }

    private suspend fun ferdigstillOppgave(
        oppgaveId: Int,
        correlationId: String,
        oppgaveVersjon: Int,
        endretAvEnhetsnr: String?,
    ) {
        obo.oppgaveRequest(HttpMethod.Patch, correlationId, oppgaveId.toString()) {
            setBody(
                PatchFerdigStillOppgaveRequest(
                    versjon = oppgaveVersjon,
                    status = OppgaveStatus.FERDIGSTILT,
                    id = oppgaveId,
                    endretAvEnhetsnr = endretAvEnhetsnr,
                )
            )
        }
    }

    suspend fun oppdaterOppgaveM2m(
        oppdaterOppgaveRequest: OppdaterOppgaveRequest,
        sykmeldingId: String,
    ) {
        m2m.oppgaveRequest(HttpMethod.Patch, sykmeldingId, oppdaterOppgaveRequest.id.toString()) {
            setBody(oppdaterOppgaveRequest)
        }
    }

    suspend fun oppdaterGosysOppgave(
        oppgaveId: String,
        sykmeldingId: String,
        oppgaveVersjon: Int,
        oppgaveStatus: OppgaveStatus,
        oppgaveBehandlesAvApplikasjon: String,
        oppgaveTilordnetRessurs: String,
        beskrivelse: String?,
        endretAvEnhetsnr: String?,
    ) {
        obo.oppgaveRequest(HttpMethod.Patch, sykmeldingId, oppgaveId) {
            setBody(
                PatchToGosysOppgaveRequest(
                    versjon = oppgaveVersjon,
                    status = oppgaveStatus,
                    id = oppgaveId.toInt(),
                    behandlesAvApplikasjon = oppgaveBehandlesAvApplikasjon,
                    tilordnetRessurs = oppgaveTilordnetRessurs,
                    beskrivelse = beskrivelse,
                    endretAvEnhetsnr = endretAvEnhetsnr,
                )
            )
        }
    }

    suspend fun oppdaterNasjonalGosysOppgave(
        oppdatertOppgave: NasjonalOppgaveResponse,
        sykmeldingId: String,
        oppgaveId: String,
    ): NasjonalOppgaveResponse {
        val result =
            m2m.oppgaveRequest(HttpMethod.Put, oppgaveId, oppdatertOppgave.id.toString()) {
                    setBody(oppdatertOppgave)
                }
                .oppgave<NasjonalOppgaveResponse>()
        log.info("OppdaterNasjonalOppgave oppgave $oppgaveId for sykmelding $sykmeldingId")
        return result
    }

    suspend fun opprettOppgave(journalpostId: String, aktoerId: String): GetOppgaveResponse {
        val today = LocalDate.now()
        return obo.oppgaveRequest(HttpMethod.Post, UUID.randomUUID().toString()) {
                setBody(
                    CreateOppgaveRequest(
                        aktoerId = aktoerId,
                        journalpostId = journalpostId,
                        tema = TEMA_SYKMELDING,
                        oppgavetype = "JFR",
                        prioritet = "NORM",
                        opprettetAvEnhetsnr = "9999",
                        aktivDato = today,
                        behandlesAvApplikasjon = "SMD",
                        behandlingstype = "ae0106",
                        fristFerdigstillelse = getFristForFerdigstillingAvOppgave(today),
                        tildeltEnhetsnr = "0393",
                    )
                )
            }
            .oppgave()
    }

    suspend fun opprettNasjonalOppgave(
        opprettNasjonalOppgave: OpprettNasjonalOppgave,
        msgId: String,
    ): NasjonalOppgaveResponse =
        m2m.oppgaveRequest(HttpMethod.Post, msgId) { setBody(opprettNasjonalOppgave) }.oppgave()
}
