package no.nav.tsm.modules.dokarkiv

import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import no.nav.tsm.core.Environment
import no.nav.tsm.core.http.DownstreamClientFactory
import no.nav.tsm.modules.dokarkiv.api.DocumentMutation
import no.nav.tsm.modules.dokarkiv.api.configureDocumentRoutes

fun Application.configureDokarkivModule() {
    val env: Environment by dependencies
    val clients: DownstreamClientFactory by dependencies
    dependencies {
        provide<DokarkivClient> { DokarkivClient(clients.obo(env.external.dokarkiv)) }
        provide(DocumentService::class)
        provide(DocumentMutation::class)
    }
    configureDocumentRoutes()
}
