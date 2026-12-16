package no.nav.sykdig.shared.config

import com.auth0.jwk.JwkProvider
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.jackson3.jackson
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.authenticate
import io.ktor.server.metrics.micrometer.MicrometerMetrics
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import no.nav.sykdig.shared.exceptions.configureStatusPages

fun Application.configureServer(
    jwks: JwkProvider,
    issuer: String,
    audience: String,
    metrics: PrometheusMeterRegistry,
    graphQL: GraphQLApi,
    healthy: suspend () -> Boolean,
    documents: Route.() -> Unit,
) {
    setupAuth(jwks, issuer, audience)
    install(ContentNegotiation) { jackson {} }
    install(DefaultHeaders) {
        header("X-Frame-Options", "SAMEORIGIN")
        header("X-Content-Type-Options", "nosniff")
        header("Cache-Control", "no-store")
    }
    install(MicrometerMetrics) {
        registry = metrics
        registerDistributionStatisticConfig = false
    }
    configureStatusPages()

    routing {
        get("/internal/health") {
            if (healthy()) {
                call.respond(mapOf("status" to "UP"))
            } else {
                call.respond(HttpStatusCode.ServiceUnavailable, mapOf("status" to "DOWN"))
            }
        }
        get("/internal/prometheus") {
            call.respondText(metrics.scrape(), ContentType.parse("text/plain; version=0.0.4"))
        }
        get("/schema.json") { call.respond(graphQL.schemaJson) }
        authenticate("jwt") {
            graphQLRoute(graphQL)
            documents()
        }
    }
}
