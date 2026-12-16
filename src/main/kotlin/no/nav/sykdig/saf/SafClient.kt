package no.nav.sykdig.saf

import io.ktor.client.request.accept
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import no.nav.sykdig.shared.applog
import no.nav.sykdig.shared.config.DownstreamClient
import no.nav.sykdig.shared.config.DownstreamException

sealed interface PdfLoadingState {
    class Good(val value: ByteArray) : PdfLoadingState

    enum class Error : PdfLoadingState {
        SAF_CLIENT_ERROR,
        EMPTY_RESPONSE,
        INVALID_FORMAT,
        SAKSBEHANDLER_IKKE_TILGANG,
    }
}

class SafClient(private val client: DownstreamClient) {
    private val log = applog()

    suspend fun getPdfFraSaf(
        journalpostId: String,
        dokumentInfoId: String,
        callId: String,
    ): PdfLoadingState {
        val journalpost = journalpostId.toLongOrNull()
        val dokument = dokumentInfoId.toLongOrNull()
        if (journalpost == null || dokument == null) {
            log.error("Ugyldig format på journalpostId eller dokumentInfoId")
            return PdfLoadingState.Error.INVALID_FORMAT
        }
        try {
            val response =
                client.request(HttpMethod.Get, "/rest/hentdokument/$journalpost/$dokument/ARKIV") {
                    contentType(ContentType.Application.FormUrlEncoded)
                    accept(ContentType.Application.Pdf)
                    header("Nav-Callid", callId)
                    header("Nav-Consumer-Id", "syk-dig-backend")
                }
            val bytes = response.bodyAsBytes()
            if (bytes.isEmpty()) {
                log.error("Tomt svar fra SAF for journalpostId $journalpostId")
                return PdfLoadingState.Error.EMPTY_RESPONSE
            }
            return PdfLoadingState.Good(bytes)
        } catch (e: DownstreamException) {
            if (e.accessDenied) {
                log.warn("Veileder har ikke tilgang til journalpostId $journalpostId")
                return PdfLoadingState.Error.SAKSBEHANDLER_IKKE_TILGANG
            }
            log.error("Feil ved henting av dokument fra SAF: ${e.status}", e)
            return PdfLoadingState.Error.SAF_CLIENT_ERROR
        }
    }
}
