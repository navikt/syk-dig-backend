package no.nav.tsm.modules.nasjonal.helsenett

import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import no.nav.tsm.core.Environment
import no.nav.tsm.core.http.DownstreamClientFactory
import no.nav.tsm.modules.nasjonal.helsenett.client.HelsenettClient
import no.nav.tsm.modules.nasjonal.helsenett.client.SmtssClient

internal fun Application.configureHelsenettModule() {
    val env: Environment by dependencies
    val clients: DownstreamClientFactory by dependencies
    dependencies {
        provide<HelsenettClient> { HelsenettClient(clients.m2m(env.external.helsenett)) }
        provide<SmtssClient> { SmtssClient(clients.m2m(env.external.smtss)) }
        provide(SykmelderService::class)
    }
}
