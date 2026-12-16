package no.nav.sykdig.nasjonal.clients

import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.http.HttpMethod
import net.logstash.logback.argument.StructuredArguments.kv
import no.nav.sykdig.shared.ReceivedSykmelding
import no.nav.sykdig.shared.ValidationResult
import no.nav.sykdig.shared.applog
import no.nav.sykdig.shared.config.DownstreamClient

class NyRegelClient(private val client: DownstreamClient) {
    private val log = applog()

    suspend fun valider(sykmelding: ReceivedSykmelding, msgId: String): ValidationResult {
        log.info("validating against rules {}", kv("sykmeldingId", sykmelding.sykmelding.id))
        return client
            .request(HttpMethod.Post, "/v1/rules/validate/papir") {
                header("Nav-CallId", msgId)
                setBody(sykmelding)
            }
            .body()
    }
}
