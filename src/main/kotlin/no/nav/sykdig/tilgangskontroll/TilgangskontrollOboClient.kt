package no.nav.sykdig.tilgangskontroll

import io.ktor.client.request.setBody
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import no.nav.sykdig.shared.applog
import no.nav.sykdig.shared.config.DownstreamClient
import no.nav.sykdig.shared.config.DownstreamException

class TilgangskontrollOboClient(private val client: DownstreamClient) {
    private val log = applog()

    suspend fun sjekkTilgangVeileder(fnr: String): Boolean {
        try {
            val response = client.request(HttpMethod.Post, "/api/v1/komplett") { setBody(fnr) }
            log.info("tilgangsmaskin svarer med httpResponse status kode: ${response.status}")
            return response.status == HttpStatusCode.NoContent
        } catch (e: DownstreamException) {
            if (e.status.value !in 400..499) throw e
            log.warn("tilgangskontroll returnerte ${e.status}")
            return false
        }
    }
}
