package no.nav.tsm.plugins

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.jackson3.jackson
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.authenticate
import io.ktor.server.metrics.micrometer.MicrometerMetrics
import io.ktor.server.plugins.callid.CallId
import io.ktor.server.plugins.callid.callIdMdc
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.request.httpMethod
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import no.nav.tsm.modules.graphql.GraphQLApi
import no.nav.tsm.modules.graphql.graphQLRoute
import org.slf4j.event.Level

private val callIdPattern = Regex("[A-Za-z0-9._-]{1,128}")

fun Application.configureServer(
    metrics: PrometheusMeterRegistry,
    graphQL: GraphQLApi,
    healthy: suspend () -> Boolean,
    documents: Route.() -> Unit,
) {
    install(CallId) {
        retrieveFromHeader("Traceparent")
        retrieveFromHeader(HttpHeaders.XRequestId)
        verify { callIdPattern.matches(it) }
    }
    install(CallLogging) {
        level = Level.DEBUG
        disableDefaultColors()
        callIdMdc("x_request_id")
        format { "${it.request.httpMethod.value} ${it.response.status()}" }
    }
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
