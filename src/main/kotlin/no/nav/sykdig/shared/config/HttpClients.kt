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
import io.ktor.server.application.Application
import io.ktor.server.plugins.di.DependencyResolver
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.plugins.di.resolve
import java.io.IOException
import kotlinx.coroutines.cancel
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
import no.nav.sykdig.shared.jsonMapper
import no.nav.sykdig.tilgangskontroll.TilgangskontrollOboClient
import no.nav.sykdig.utenlandsk.poststed.LeaderElection
import no.nav.sykdig.utenlandsk.poststed.client.KodeverkClient
import no.nav.tsm.ktor.auth.texas.Texas
import no.nav.tsm.ktor.logger
import tools.jackson.databind.JsonNode

private const val RETRY_HTTP_CLIENT = "RetryHttpClient"

fun Application.configureHttpClients() {
    val env: Environment by dependencies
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
        provide<Texas> { Texas(resolve(), env.texas) }
        provide<EntraTokens> {
            EntraTokens(resolve(), resolve(RETRY_HTTP_CLIENT), env.tokenExchangeEndpoint)
        }
        provide<OppgaveClient> { OppgaveClient(obo(env.oppgave), m2m(env.oppgave)) }
        provide<SafClient> { SafClient(obo(env.saf)) }
        provide<SafJournalpostGraphQlClient> {
            SafJournalpostGraphQlClient(obo(env.saf), m2m(env.saf))
        }
        provide<DokarkivClient> { DokarkivClient(obo(env.dokarkiv)) }
        provide<TilgangskontrollOboClient> { TilgangskontrollOboClient(obo(env.tilgangsmaskin)) }
        provide<PdlClient> { PdlClient(m2m(env.pdl)) }
        provide<NyRegelClient> { NyRegelClient(m2m(env.syfosmregler)) }
        provide<HelsenettClient> { HelsenettClient(m2m(env.helsenett)) }
        provide<SmtssClient> { SmtssClient(m2m(env.smtss)) }
        provide<KodeverkClient> { KodeverkClient(m2m(env.kodeverk)) }
        provide<LeaderElection> { LeaderElection(resolve(RETRY_HTTP_CLIENT), env.electorPath) }
    }
}

private suspend fun DependencyResolver.m2m(endpoint: ServiceEndpoint) =
    DownstreamClient(resolve(RETRY_HTTP_CLIENT), endpoint, resolve<EntraTokens>()::application)

private suspend fun DependencyResolver.obo(endpoint: ServiceEndpoint) =
    DownstreamClient(resolve(RETRY_HTTP_CLIENT), endpoint, resolve<EntraTokens>()::onBehalfOf)

fun HttpClientConfig<*>.configureHttpClient() {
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
    private val accessToken: suspend (ServiceEndpoint) -> String,
) {
    private val log = logger()

    suspend fun request(
        method: HttpMethod,
        path: String = "",
        configure: HttpRequestBuilder.() -> Unit = {},
    ): HttpResponse {
        val token = accessToken(endpoint)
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
