package no.nav.sykdig.shared.config

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.apache5.Apache5
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.jackson3.jackson
import java.io.IOException
import no.nav.sykdig.Environment
import no.nav.sykdig.ServiceEndpoint
import no.nav.sykdig.dokarkiv.DokarkivClient
import no.nav.sykdig.gosys.OppgaveClient
import no.nav.sykdig.nasjonal.clients.NyRegelClient
import no.nav.sykdig.nasjonal.helsenett.client.HelsenettClient
import no.nav.sykdig.nasjonal.helsenett.client.SmtssClient
import no.nav.sykdig.pdl.client.PdlClient
import no.nav.sykdig.saf.SafClient
import no.nav.sykdig.saf.SafJournalpostGraphQlClient
import no.nav.sykdig.shared.applog
import no.nav.sykdig.shared.jsonMapper
import no.nav.sykdig.tilgangskontroll.TilgangskontrollOboClient
import no.nav.sykdig.utenlandsk.poststed.LeaderElection
import no.nav.sykdig.utenlandsk.poststed.client.KodeverkClient
import tools.jackson.databind.JsonNode

fun HttpClientConfig<*>.configureHttpClient() {
    followRedirects = false
    install(ContentNegotiation) { jackson {} }
    install(HttpRequestRetry) {
        retryIf(3) { request, response ->
            request.method == HttpMethod.Get && response.status.value in 500..599
        }
        retryOnExceptionIf(3) { request, cause ->
            request.method == HttpMethod.Get && cause is IOException
        }
        exponentialDelay()
    }
    install(HttpTimeout) {
        connectTimeoutMillis = 20_000
        socketTimeoutMillis = 20_000
        requestTimeoutMillis = 20_000
    }
}

class HttpClients(
    env: Environment,
    private val http: HttpClient = HttpClient(Apache5) { configureHttpClient() },
) : AutoCloseable {
    private val azure =
        AzureAdClient(http, env.azureTokenEndpoint, env.azureAppClientId, env.azureAppClientSecret)

    private fun m2m(endpoint: ServiceEndpoint) =
        DownstreamClient(http, endpoint, azure::clientCredentials)

    private fun obo(endpoint: ServiceEndpoint) = DownstreamClient(http, endpoint, azure::onBehalfOf)

    val oppgave = OppgaveClient(obo(env.oppgave), m2m(env.oppgave))
    val saf = SafClient(obo(env.saf))
    val safJournalpost = SafJournalpostGraphQlClient(obo(env.saf), m2m(env.saf))
    val dokarkiv = DokarkivClient(obo(env.dokarkiv))
    val tilgangsmaskin = TilgangskontrollOboClient(obo(env.tilgangsmaskin))
    val pdl = PdlClient(m2m(env.pdl))
    val regel = NyRegelClient(m2m(env.syfosmregler))
    val helsenett = HelsenettClient(m2m(env.helsenett))
    val smtss = SmtssClient(m2m(env.smtss))
    val kodeverk = KodeverkClient(m2m(env.kodeverk))
    val leaderElection = LeaderElection(http, env.electorPath)

    override fun close() = http.close()
}

class DownstreamException(val status: HttpStatusCode, val responseBody: String) :
    RuntimeException("Downstream request failed: $status") {
    val accessDenied = status == HttpStatusCode.Unauthorized || status == HttpStatusCode.Forbidden
}

class DownstreamClient(
    private val http: HttpClient,
    private val endpoint: ServiceEndpoint,
    private val accessToken: suspend (String) -> String,
) {
    private val log = applog()

    suspend fun request(
        method: HttpMethod,
        path: String = "",
        configure: HttpRequestBuilder.() -> Unit = {},
    ): HttpResponse {
        val token = accessToken(endpoint.scope)
        val response =
            http.request(endpoint.url + path) {
                this.method = method
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                configure()
            }
        if (!response.status.isSuccess()) {
            throw DownstreamException(response.status, response.bodyAsText())
        }
        return response
    }

    suspend fun query(
        query: String,
        variables: Map<String, String>,
        path: String = "",
        configure: HttpRequestBuilder.() -> Unit = {},
    ): JsonNode {
        val response =
            request(HttpMethod.Post, path) {
                configure()
                setBody(mapOf("query" to query, "variables" to variables))
            }
        val json = jsonMapper.readTree(response.bodyAsText())
        json.path("errors").forEach {
            log.error("GraphQL error from ${endpoint.url}: ${it.path("message").asString()}")
        }
        return json.required("data").requireNonNull()
    }
}
