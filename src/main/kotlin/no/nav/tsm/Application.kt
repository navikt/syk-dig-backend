package no.nav.tsm

import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopPreparing
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.plugins.di.resolve
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import no.nav.tsm.core.Environment
import no.nav.tsm.core.db.Database
import no.nav.tsm.core.http.configureHttpClients
import no.nav.tsm.core.metrics.MetricRegister
import no.nav.tsm.modules.dokarkiv.DocumentService
import no.nav.tsm.modules.dokarkiv.api.DocumentMutation
import no.nav.tsm.modules.dokarkiv.api.documentRoutes
import no.nav.tsm.modules.gosys.GosysService
import no.nav.tsm.modules.graphql.GraphQLApi
import no.nav.tsm.modules.jobs.configureKafkaModule
import no.nav.tsm.modules.nasjonal.api.NasjonalOppgaveDataFetcher
import no.nav.tsm.modules.nasjonal.db.NasjonalOppgaveRepository
import no.nav.tsm.modules.nasjonal.db.NasjonalSykmeldingRepository
import no.nav.tsm.modules.nasjonal.helsenett.SykmelderService
import no.nav.tsm.modules.nasjonal.mapping.NasjonalSykmeldingMapper
import no.nav.tsm.modules.nasjonal.services.*
import no.nav.tsm.modules.pdl.PersonService
import no.nav.tsm.modules.saf.SafClient
import no.nav.tsm.modules.saf.SafJournalpostService
import no.nav.tsm.modules.tilgangskontroll.OppgaveSecurityService
import no.nav.tsm.modules.utenlandsk.api.JournalpostDataFetcher
import no.nav.tsm.modules.utenlandsk.api.UtenlandskOppgaveDataFetcher
import no.nav.tsm.modules.utenlandsk.db.JournalpostSykmeldingRepository
import no.nav.tsm.modules.utenlandsk.db.OppgaveRepository
import no.nav.tsm.modules.utenlandsk.db.PoststedRepository
import no.nav.tsm.modules.utenlandsk.poststed.PoststedCronJob
import no.nav.tsm.modules.utenlandsk.poststed.api.AdresseDataFetchers
import no.nav.tsm.modules.utenlandsk.services.*
import no.nav.tsm.plugins.configureAuthentication
import no.nav.tsm.plugins.configureServer

fun Application.module() {
    configureDependencies()
    configureAuthentication()
    configureHttpClients()
    val db = configureDatabase()
    configureServices()

    val poststedJob: PoststedCronJob by dependencies
    val jobs = configureKafkaModule() + launch(Dispatchers.IO) { poststedJob.schedule() }
    monitor.subscribe(ApplicationStopPreparing) { jobs.forEach { it.cancel() } }
    configureApi { jobs.all { it.isActive } && db.isHealthy() }
}

private fun Application.configureApi(healthy: suspend () -> Boolean) {
    val registry: PrometheusMeterRegistry by dependencies
    val api: GraphQLApi by dependencies
    val security: OppgaveSecurityService by dependencies
    val nasjonal: NasjonalOppgaveService by dependencies
    val sykDig: SykDigOppgaveService by dependencies
    val saf: SafClient by dependencies

    configureServer(registry, api, healthy) { documentRoutes(security, nasjonal, sykDig, saf) }
}

private fun Application.configureDependencies() {
    dependencies {
        provide<Environment> { Environment() }
        provide<PrometheusMeterRegistry> {
            PrometheusMeterRegistry(PrometheusConfig.DEFAULT)
        } cleanup { it.close() }
        provide(MetricRegister::class)
    }
}

private fun Application.configureDatabase(): Database {
    val env: Environment by dependencies
    dependencies {
        provide<Database> { Database(env.databaseUrl, env.databaseUsername, env.databasePassword) }
        provide(OppgaveRepository::class)
        provide(JournalpostSykmeldingRepository::class)
        provide(PoststedRepository::class)
        provide(NasjonalOppgaveRepository::class)
        provide(NasjonalSykmeldingRepository::class)
    }
    val db: Database by dependencies
    db.flyway.migrate()
    return db
}

private fun Application.configureServices() {
    val env: Environment by dependencies
    dependencies {
        provide(NasjonalDbService::class)
        provide(PersonService::class)
        provide(GosysService::class)
        provide(SykmelderService::class)
        provide(SafJournalpostService::class)
        provide(DocumentService::class)
        provide(FerdigstillingService::class)
        provide(SykDigOppgaveService::class)
        provide(RegelvalideringService::class)
        provide(UtenlandskOppgaveService::class)
        provide(SykmeldingService::class)
        provide(JournalpostService::class)
        provide(NasjonalSykmeldingMapper::class)
        provide(NasjonalRegelvalideringService::class)
        provide(NasjonalFerdigstillingService::class)
        provide(NasjonalOppgaveService::class)
        provide(PasientNavnService::class)
        provide<OppgaveSecurityService> {
            OppgaveSecurityService(
                resolve(),
                resolve(),
                resolve(),
                resolve(),
                resolve(),
                env.korrigeringGroupId,
                env.nasjonalGroupId,
                env.utlandGroupId,
                resolve(),
            )
        }
        provide(UtenlandskOppgaveDataFetcher::class)
        provide(NasjonalOppgaveDataFetcher::class)
        provide(JournalpostDataFetcher::class)
        provide(DocumentMutation::class)
        provide(AdresseDataFetchers::class)
        provide(GraphQLApi::class)
        provide(PoststedCronJob::class)
    }
}
