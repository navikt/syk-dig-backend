package no.nav.sykdig.nasjonal.helsenett.client

import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import no.nav.sykdig.nasjonal.helsenett.Behandler
import no.nav.sykdig.shared.applog
import no.nav.sykdig.shared.config.DownstreamClient
import no.nav.sykdig.shared.config.DownstreamException
import no.nav.sykdig.shared.exceptions.SykmelderNotFoundException

class HelsenettClient(private val client: DownstreamClient) {
    private val log = applog()

    suspend fun getBehandler(hprNummer: String, callId: String): Behandler {
        log.info("Henter behandler fra syfohelsenettproxy for callId {}", callId)
        val response =
            try {
                client.request(HttpMethod.Get, "/api/v2/behandlerMedHprNummer") {
                    header("Nav-CallId", callId)
                    header("hprNummer", hprNummer)
                }
            } catch (e: DownstreamException) {
                if (e.status != HttpStatusCode.NotFound) throw e
                throw SykmelderNotFoundException("Behandler ikke funnet for hprNummer $hprNummer")
            }
        if (response.status == HttpStatusCode.NoContent || response.contentLength() == 0L) {
            throw SykmelderNotFoundException("Behandler ikke funnet for hprNummer $hprNummer")
        }
        return response.body()
    }
}
