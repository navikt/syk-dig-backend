package no.nav.tsm.modules.gosys

import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import no.nav.tsm.core.Environment
import no.nav.tsm.core.http.DownstreamClientFactory

fun Application.configureGosysModule() {
    val env: Environment by dependencies
    val clients: DownstreamClientFactory by dependencies
    dependencies {
        provide<OppgaveClient> { OppgaveClient(clients.obo(env.oppgave), clients.m2m(env.oppgave)) }
        provide(GosysService::class)
    }
}
