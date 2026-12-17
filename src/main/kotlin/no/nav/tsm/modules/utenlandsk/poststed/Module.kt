package no.nav.tsm.modules.utenlandsk.poststed

import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.plugins.di.resolve
import no.nav.tsm.core.Environment
import no.nav.tsm.core.http.DownstreamClientFactory
import no.nav.tsm.core.http.RETRY_HTTP_CLIENT
import no.nav.tsm.modules.utenlandsk.db.PoststedRepository
import no.nav.tsm.modules.utenlandsk.poststed.api.AdresseDataFetchers
import no.nav.tsm.modules.utenlandsk.poststed.client.KodeverkClient

internal fun Application.configurePoststedModule() {
    val env: Environment by dependencies
    val clients: DownstreamClientFactory by dependencies
    dependencies {
        provide<KodeverkClient> { KodeverkClient(clients.m2m(env.external.kodeverk)) }
        provide<LeaderElection> {
            LeaderElection(resolve(RETRY_HTTP_CLIENT), env.runtime.electorPath)
        }
        provide(PoststedRepository::class)
        provide(AdresseDataFetchers::class)
        provide(PoststedCronJob::class)
    }
}
