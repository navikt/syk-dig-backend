package no.nav.sykdig.nasjonal.helsenett.client

import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import net.logstash.logback.argument.StructuredArguments
import no.nav.sykdig.shared.LoggingMeta
import no.nav.sykdig.shared.applog
import no.nav.sykdig.shared.config.DownstreamClient
import no.nav.sykdig.shared.config.DownstreamException

class SmtssClient(private val client: DownstreamClient) {
    private val log = applog()

    suspend fun findBestTssInfotrygd(
        samhandlerFnr: String,
        samhandlerOrgName: String,
        loggingMeta: LoggingMeta,
        sykmeldingId: String,
    ): String? {
        try {
            val response =
                client.request(HttpMethod.Get, "/api/v1/samhandler/infotrygd") {
                    header("samhandlerFnr", samhandlerFnr)
                    header("samhandlerOrgName", samhandlerOrgName)
                    header("requestId", sykmeldingId)
                }
            if (response.status == HttpStatusCode.NoContent || response.contentLength() == 0L)
                return null
            return response.body<TSSident>().tssid
        } catch (e: DownstreamException) {
            if (e.status.value !in 400..499) throw e
            log.warn(
                "smtss responded with an error code {} for {}",
                e.status,
                StructuredArguments.fields(loggingMeta),
            )
            return null
        }
    }
}

data class TSSident(val tssid: String)
