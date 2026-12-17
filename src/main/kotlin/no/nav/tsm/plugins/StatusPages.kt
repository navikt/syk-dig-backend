package no.nav.tsm.plugins

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.UnsupportedMediaTypeException
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respondText
import java.io.IOException
import kotlinx.coroutines.CancellationException
import no.nav.tsm.core.exceptions.IkkeTilgangException
import no.nav.tsm.core.exceptions.NoOppgaveException
import no.nav.tsm.core.exceptions.SykmelderNotFoundException
import no.nav.tsm.core.http.DownstreamException
import no.nav.tsm.core.utils.applog

fun Application.configureStatusPages() {
    val log = applog("no.nav.tsm.plugins.StatusPagesKt")
    install(StatusPages) {
        exception<BadRequestException> { call, cause ->
            log.warn("Bad request", cause)
            call.respondText("Bad request", status = HttpStatusCode.BadRequest)
        }
        exception<UnsupportedMediaTypeException> { call, cause ->
            log.warn("Unsupported media type", cause)
            call.respondText("Unsupported media type", status = HttpStatusCode.UnsupportedMediaType)
        }
        exception<IkkeTilgangException> { call, cause ->
            log.warn("Access denied: ${cause.message}")
            call.respondText(
                "Veileder har ikke tilgang til oppgaven.",
                status = HttpStatusCode.Forbidden,
            )
        }
        exception<SykmelderNotFoundException> { call, cause ->
            log.warn("Sykmelder not found", cause)
            call.respondText("Sykmelder not found", status = HttpStatusCode.NotFound)
        }
        exception<NoOppgaveException> { call, cause ->
            log.warn("Oppgave not found", cause)
            call.respondText("Fant ikke oppgave", status = HttpStatusCode.NotFound)
        }
        exception<DownstreamException> { call, cause ->
            log.error("Downstream error: ${cause.status}", cause)
            val message =
                when {
                    cause.accessDenied -> "Veileder har ikke tilgang til oppgaven."
                    cause.status.value in 400..499 -> cause.responseBody
                    else -> "Internal server error occurred."
                }
            call.respondText(message, status = cause.status)
        }
        exception<IOException> { call, cause ->
            log.error("I/O error", cause)
            if (cause.message?.contains("Broken pipe") == true) {
                call.respondText(
                    "Client closed the connection.",
                    status = HttpStatusCode.BadRequest,
                )
            } else {
                call.respondText(
                    "Internal server error occurred.",
                    status = HttpStatusCode.InternalServerError,
                )
            }
        }
        exception<Exception> { call, cause ->
            if (cause is CancellationException) throw cause
            log.error("Unhandled exception", cause)
            call.respondText(
                "Internal server error occurred.",
                status = HttpStatusCode.InternalServerError,
            )
        }
    }
}
