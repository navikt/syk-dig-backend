package no.nav.tsm.plugins

import io.ktor.client.HttpClient
import io.ktor.client.engine.apache5.Apache5
import io.ktor.client.plugins.HttpTimeout
import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.plugins.di.resolve
import kotlinx.coroutines.cancel
import no.nav.tsm.core.Environment
import no.nav.tsm.core.common.ReceivedSykmelding
import no.nav.tsm.core.http.DownstreamClientFactory
import no.nav.tsm.core.http.RETRY_HTTP_CLIENT
import no.nav.tsm.core.http.configureHttpClient
import no.nav.tsm.core.initializeEnvironment
import no.nav.tsm.core.kafka.OK_SYKMELDING_TOPIC
import no.nav.tsm.core.kafka.SykmeldingProducer
import no.nav.tsm.ktor.auth.texas.Texas
import no.nav.tsm.ktor.auth.texas.TexasConfiguration
import no.nav.tsm.ktor.nais.RuntimeCluster
import org.apache.kafka.clients.producer.Producer

fun Application.configureDependencies() {
    val config = environment.config
    val env: Environment by dependencies
    dependencies {
        provide<Environment> { initializeEnvironment(config) }
        provide<RuntimeCluster> { env.runtime.env }
        provide<HttpClient> { baseHttpClient() } cleanup { it.engine.cancel() }
        provide<HttpClient>(RETRY_HTTP_CLIENT) {
            resolve<HttpClient>().config { configureHttpClient() }
        }
        provide<TexasConfiguration> { env.texas }
        provide(Texas::class)
        provide(DownstreamClientFactory::class)
        provide<Producer<String, ReceivedSykmelding>> { env.kafka.producer(OK_SYKMELDING_TOPIC) }
        provide<SykmeldingProducer> {
            SykmeldingProducer(resolve(), env.runtime.appName, env.runtime.namespace)
        }
    }
}

private fun baseHttpClient() =
    HttpClient(Apache5) {
        followRedirects = false
        install(HttpTimeout) {
            connectTimeoutMillis = 20_000
            socketTimeoutMillis = 20_000
            requestTimeoutMillis = 20_000
        }
    }
