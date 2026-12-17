package no.nav.tsm.modules.nasjonal

import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import no.nav.tsm.core.Environment
import no.nav.tsm.core.http.DownstreamClientFactory
import no.nav.tsm.modules.nasjonal.api.NasjonalOppgaveDataFetcher
import no.nav.tsm.modules.nasjonal.clients.NyRegelClient
import no.nav.tsm.modules.nasjonal.db.NasjonalOppgaveRepository
import no.nav.tsm.modules.nasjonal.db.NasjonalSykmeldingRepository
import no.nav.tsm.modules.nasjonal.kafka.NasjonalKafkaService
import no.nav.tsm.modules.nasjonal.kafka.NasjonalOppgaveListener
import no.nav.tsm.modules.nasjonal.mapping.NasjonalSykmeldingMapper
import no.nav.tsm.modules.nasjonal.services.*

internal fun Application.configureNasjonalDependencies() {
    val env: Environment by dependencies
    val clients: DownstreamClientFactory by dependencies
    dependencies {
        provide<NyRegelClient> { NyRegelClient(clients.m2m(env.external.syfosmregler)) }
        provide(NasjonalOppgaveRepository::class)
        provide(NasjonalSykmeldingRepository::class)
        provide(NasjonalDbService::class)
        provide(NasjonalSykmeldingMapper::class)
        provide(NasjonalRegelvalideringService::class)
        provide(NasjonalKafkaService::class)
        provide(NasjonalFerdigstillingService::class)
        provide(NasjonalOppgaveService::class)
        provide(PasientNavnService::class)
        provide(NasjonalOppgaveDataFetcher::class)
        provide(NasjonalOppgaveListener::class)
    }
}
