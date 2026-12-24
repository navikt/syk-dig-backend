package no.nav.tsm.modules.saf

import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import no.nav.tsm.core.Environment
import no.nav.tsm.core.http.DownstreamClientFactory

fun Application.configureSafModule() {
    val env: Environment by dependencies
    val clients: DownstreamClientFactory by dependencies
    dependencies {
        provide<SafClient> { SafClient(clients.obo(env.external.saf)) }
        provide<SafJournalpostGraphQlClient> {
            SafJournalpostGraphQlClient(
                clients.obo(env.external.saf),
                clients.m2m(env.external.saf),
            )
        }
        provide(SafJournalpostService::class)
    }
}
