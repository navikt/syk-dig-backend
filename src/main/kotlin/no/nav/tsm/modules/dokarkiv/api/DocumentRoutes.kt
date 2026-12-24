package no.nav.tsm.modules.dokarkiv.api

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.util.escapeHTML
import java.io.IOException
import java.util.UUID
import no.nav.tsm.core.auth.withUser
import no.nav.tsm.ktor.logger
import no.nav.tsm.modules.nasjonal.services.NasjonalOppgaveService
import no.nav.tsm.modules.saf.PdfLoadingState
import no.nav.tsm.modules.saf.SafClient
import no.nav.tsm.modules.tilgangskontroll.OppgaveSecurityService
import no.nav.tsm.modules.tilgangskontroll.requireAccess
import no.nav.tsm.modules.utenlandsk.services.SykDigOppgaveService
import no.nav.tsm.plugins.JWT_AUTH

private val log = logger()

internal fun Application.configureDocumentRoutes() {
    val security: OppgaveSecurityService by dependencies
    val nasjonal: NasjonalOppgaveService by dependencies
    val utenlandsk: SykDigOppgaveService by dependencies
    val saf: SafClient by dependencies

    routing { authenticate(JWT_AUTH) { documentRoutes(security, nasjonal, utenlandsk, saf) } }
}

private fun Route.documentRoutes(
    security: OppgaveSecurityService,
    nasjonal: NasjonalOppgaveService,
    utenlandsk: SykDigOppgaveService,
    saf: SafClient,
) {
    route("/api/document") {
        get("/nasjonal/{oppgaveId}/{dokumentInfoId}") {
            val oppgaveId = requireNotNull(call.pathParameters["oppgaveId"])
            val dokumentInfoId = requireNotNull(call.pathParameters["dokumentInfoId"])
            val pdf =
                call.withUser {
                    requireAccess(
                        security.hasAccessToNasjonalOppgave(
                            oppgaveId,
                            "/document/nasjonal/{oppgaveId}/{dokumentInfoId}",
                        )
                    )
                    nasjonal.getRegisterPdf(oppgaveId, dokumentInfoId)
                }
            call.respondPdf(pdf)
        }
        get("/journalpost/{journalpostId}/{dokumentInfoId}") {
            val journalpostId = requireNotNull(call.pathParameters["journalpostId"])
            val dokumentInfoId = requireNotNull(call.pathParameters["dokumentInfoId"])
            val pdf =
                call.withUser {
                    requireAccess(security.hasAccessToJournalpostId(journalpostId))
                    saf.getPdfFraSaf(journalpostId, dokumentInfoId, UUID.randomUUID().toString())
                }
            call.respondPdf(pdf)
        }
        get("/{oppgaveId}/{dokumentInfoId}") {
            val oppgaveId = requireNotNull(call.pathParameters["oppgaveId"])
            val requestedId = requireNotNull(call.pathParameters["dokumentInfoId"])
            call.withUser {
                requireAccess(security.hasAccessToOppgave(oppgaveId))
                val oppgave = utenlandsk.getOppgave(oppgaveId)
                val dokumentInfoId =
                    when {
                        requestedId == "primary" ->
                            oppgave.dokumentInfoId
                                ?: run {
                                    log.error("oppgave: $oppgaveId mangler dokumentInfoId")
                                    return@withUser call.respondHtml(
                                        "oppgave: $oppgaveId mangler dokumentInfoId",
                                        HttpStatusCode.BadRequest,
                                    )
                                }
                        requestedId == oppgave.dokumentInfoId ||
                            oppgave.dokumenter.any { it.dokumentInfoId == requestedId } ->
                            requestedId
                        else -> {
                            log.error("$requestedId er ikke en del av oppgave $oppgaveId")
                            return@withUser call.respondHtml(
                                "dokumentInfoId: $requestedId er ikke gyldig for oppgaven",
                                HttpStatusCode.BadRequest,
                            )
                        }
                    }
                val pdf =
                    try {
                        saf.getPdfFraSaf(
                            oppgave.journalpostId,
                            dokumentInfoId,
                            oppgave.sykmeldingId.toString(),
                        )
                    } catch (e: IOException) {
                        val message =
                            "Noe gikk galt ved henting av pdf for oppgave med id $oppgaveId"
                        log.error(message, e)
                        return@withUser call.respondHtml(
                            message,
                            HttpStatusCode.InternalServerError,
                        )
                    }
                call.respondPdf(pdf)
            }
        }
    }
}

private suspend fun ApplicationCall.respondPdf(result: PdfLoadingState) {
    when (result) {
        is PdfLoadingState.Good -> respondBytes(result.value, ContentType.Application.Pdf)
        PdfLoadingState.Error.EMPTY_RESPONSE -> respondHtml("Tomt svar frå SAF")
        PdfLoadingState.Error.INVALID_FORMAT ->
            respondHtml("JournalpostId eller DocumentId er på feil format.")
        PdfLoadingState.Error.SAKSBEHANDLER_IKKE_TILGANG ->
            respondHtml("Veileder har ikke tilgang til journalpost.")
        PdfLoadingState.Error.SAF_CLIENT_ERROR ->
            respondHtml("SAF client feil har oppstått. Sjekk loggen")
    }
}

private suspend fun ApplicationCall.respondHtml(
    message: String,
    status: HttpStatusCode = HttpStatusCode.OK,
) {
    respondText(
        "<html><body><h1>${message.escapeHTML()}</h1></body></html>",
        ContentType.Text.Html,
        status,
    )
}
