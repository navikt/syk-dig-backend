package no.nav.tsm.plugins

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.metrics.micrometer.MicrometerMetrics
import io.ktor.server.plugins.callid.CallId
import io.ktor.server.plugins.callid.callIdMdc
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.request.httpMethod
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import kotlinx.coroutines.Job
import no.nav.tsm.core.db.Database
import no.nav.tsm.core.metrics.MetricRegister
import org.slf4j.event.Level

private val callIdPattern = Regex("[A-Za-z0-9._-]{1,128}")

fun Application.configureMonitoring() {
    dependencies {
        provide<PrometheusMeterRegistry> {
            PrometheusMeterRegistry(PrometheusConfig.DEFAULT)
        } cleanup { it.close() }
        provide(MetricRegister::class)
    }
    val metrics: PrometheusMeterRegistry by dependencies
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
    install(MicrometerMetrics) {
        registry = metrics
        registerDistributionStatisticConfig = false
    }

    val jobs: List<Job> by dependencies
    val db: Database by dependencies
    fun alive() = jobs.all { it.isActive }

    routing {
        route("/internal") {
            get("health/alive") { call.respondHealth(alive()) }
            for (path in listOf("health/ready", "health")) {
                get(path) { call.respondHealth(alive() && db.isHealthy()) }
            }
            for (path in listOf("metrics", "prometheus")) {
                get(path) {
                    call.respondText(
                        metrics.scrape(),
                        ContentType.parse("text/plain; version=0.0.4"),
                    )
                }
            }
        }
    }
}

private suspend fun ApplicationCall.respondHealth(healthy: Boolean) {
    if (healthy) {
        respond(mapOf("status" to "UP"))
    } else {
        respond(HttpStatusCode.ServiceUnavailable, mapOf("status" to "DOWN"))
    }
}
