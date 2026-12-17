package no.nav.tsm.modules.pdl

import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import no.nav.tsm.core.Environment
import no.nav.tsm.core.http.DownstreamClientFactory
import no.nav.tsm.modules.pdl.client.PdlClient

fun Application.configurePdlModule() {
    val env: Environment by dependencies
    val clients: DownstreamClientFactory by dependencies
    dependencies {
        provide<PdlClient> { PdlClient(clients.m2m(env.external.pdl)) }
        provide(PersonService::class)
    }
}
