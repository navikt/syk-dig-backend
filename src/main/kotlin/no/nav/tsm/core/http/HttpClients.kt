package no.nav.tsm.core.http

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.apache5.Apache5
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.callid.CallId
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.jackson3.jackson
import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.plugins.di.resolve
import java.io.IOException
import kotlinx.coroutines.cancel
import no.nav.tsm.core.Environment
import no.nav.tsm.core.ServiceEndpoint
import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.ktor.auth.texas.Texas
import no.nav.tsm.ktor.auth.texas.TexasConfiguration
import no.nav.tsm.ktor.auth.texas.TexasToken
import no.nav.tsm.ktor.logger
import no.nav.tsm.modules.dokarkiv.DokarkivClient
import no.nav.tsm.modules.gosys.OppgaveClient
import no.nav.tsm.modules.nasjonal.clients.NyRegelClient
import no.nav.tsm.modules.nasjonal.helsenett.client.HelsenettClient
import no.nav.tsm.modules.nasjonal.helsenett.client.SmtssClient
import no.nav.tsm.modules.pdl.client.PdlClient
import no.nav.tsm.modules.saf.SafClient
import no.nav.tsm.modules.saf.SafJournalpostGraphQlClient
import no.nav.tsm.modules.tilgangskontroll.TilgangskontrollOboClient
import no.nav.tsm.modules.utenlandsk.poststed.LeaderElection
import no.nav.tsm.modules.utenlandsk.poststed.client.KodeverkClient
import tools.jackson.databind.JsonNode

internal const val RETRY_HTTP_CLIENT = "RetryHttpClient"
private val correlationHeaders =
    listOf("Nav-CallId", "Nav-Call-Id", "X-Correlation-ID", "requestId")

fun Application.configureHttpClients() {
    val env: Environment by dependencies
    val clients: DownstreamClientFactory by dependencies
    dependencies {
        provide<HttpClient> {
            HttpClient(Apache5) {
                followRedirects = false
                install(HttpTimeout) {
                    connectTimeoutMillis = 20_000
                    socketTimeoutMillis = 20_000
                    requestTimeoutMillis = 20_000
                }
            }
        } cleanup { it.engine.cancel() }
        provide<HttpClient>(RETRY_HTTP_CLIENT) {
            resolve<HttpClient>().config { configureHttpClient() }
        }
        provide<TexasConfiguration> { env.texas }
        provide(Texas::class)
        provide(DownstreamClientFactory::class)
        provide<OppgaveClient> { OppgaveClient(clients.obo(env.oppgave), clients.m2m(env.oppgave)) }
        provide<SafClient> { SafClient(clients.obo(env.saf)) }
        provide<SafJournalpostGraphQlClient> {
            SafJournalpostGraphQlClient(clients.obo(env.saf), clients.m2m(env.saf))
        }
        provide<DokarkivClient> { DokarkivClient(clients.obo(env.dokarkiv)) }
        provide<TilgangskontrollOboClient> {
            TilgangskontrollOboClient(clients.obo(env.tilgangsmaskin))
        }
        provide<PdlClient> { PdlClient(clients.m2m(env.pdl)) }
        provide<NyRegelClient> { NyRegelClient(clients.m2m(env.syfosmregler)) }
        provide<HelsenettClient> { HelsenettClient(clients.m2m(env.helsenett)) }
        provide<SmtssClient> { SmtssClient(clients.m2m(env.smtss)) }
        provide<KodeverkClient> { KodeverkClient(clients.m2m(env.kodeverk)) }
        provide<LeaderElection> { LeaderElection(resolve(RETRY_HTTP_CLIENT), env.electorPath) }
    }
}

fun HttpClientConfig<*>.configureHttpClient() {
    install(CallId) {
        intercept { request, callId ->
            if (
                HttpHeaders.Authorization in request.headers &&
                    correlationHeaders.none { it in request.headers }
            ) {
                request.header("Nav-CallId", callId)
            }
        }
    }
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
}

class DownstreamException(val status: HttpStatusCode, val responseBody: String) :
    RuntimeException("Downstream request failed: $status") {
    val accessDenied = status == HttpStatusCode.Unauthorized || status == HttpStatusCode.Forbidden
}

class DownstreamClient(
    private val http: HttpClient,
    private val endpoint: ServiceEndpoint,
    private val accessToken: suspend (ServiceEndpoint) -> TexasToken,
) {
    private val log = logger()

    suspend fun request(
        method: HttpMethod,
        path: String = "",
        configure: HttpRequestBuilder.() -> Unit = {},
    ): HttpResponse {
        val token = accessToken(endpoint).token
        check(token.isNotBlank()) { "Empty access token from Texas" }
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
