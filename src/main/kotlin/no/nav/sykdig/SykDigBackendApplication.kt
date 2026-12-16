package no.nav.sykdig

import com.auth0.jwk.JwkProviderBuilder
import io.ktor.server.application.Application
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.plugins.di.resolve
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import java.net.URI
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import no.nav.sykdig.dokarkiv.DocumentService
import no.nav.sykdig.dokarkiv.api.DocumentMutation
import no.nav.sykdig.dokarkiv.api.documentRoutes
import no.nav.sykdig.gosys.GosysService
import no.nav.sykdig.nasjonal.api.NasjonalOppgaveDataFetcher
import no.nav.sykdig.nasjonal.db.NasjonalOppgaveRepository
import no.nav.sykdig.nasjonal.db.NasjonalSykmeldingRepository
import no.nav.sykdig.nasjonal.helsenett.SykmelderService
import no.nav.sykdig.nasjonal.kafka.NasjonalKafkaService
import no.nav.sykdig.nasjonal.kafka.NasjonalOppgaveListener
import no.nav.sykdig.nasjonal.mapping.NasjonalSykmeldingMapper
import no.nav.sykdig.nasjonal.services.*
import no.nav.sykdig.pdl.PersonService
import no.nav.sykdig.saf.SafClient
import no.nav.sykdig.saf.SafJournalpostService
import no.nav.sykdig.shared.Database
import no.nav.sykdig.shared.ReceivedSykmelding
import no.nav.sykdig.shared.config.GraphQLApi
import no.nav.sykdig.shared.config.configureHttpClients
import no.nav.sykdig.shared.config.configureServer
import no.nav.sykdig.shared.config.kafka.SYK_DIG_OPPGAVE_TOPIC
import no.nav.sykdig.shared.kafka.SykmeldingProducer
import no.nav.sykdig.shared.kafka.startConsumer
import no.nav.sykdig.shared.metrics.MetricRegister
import no.nav.sykdig.tilgangskontroll.OppgaveSecurityService
import no.nav.sykdig.utenlandsk.api.JournalpostDataFetcher
import no.nav.sykdig.utenlandsk.api.UtenlandskOppgaveDataFetcher
import no.nav.sykdig.utenlandsk.db.JournalpostSykmeldingRepository
import no.nav.sykdig.utenlandsk.db.OppgaveRepository
import no.nav.sykdig.utenlandsk.db.PoststedRepository
import no.nav.sykdig.utenlandsk.kafka.MottaOppgaverFraKafka
import no.nav.sykdig.utenlandsk.kafka.OppgaveListener
import no.nav.sykdig.utenlandsk.kafka.SykDigOppgaveListener
import no.nav.sykdig.utenlandsk.models.CreateSykmeldingKafkaMessage
import no.nav.sykdig.utenlandsk.poststed.PoststedCronJob
import no.nav.sykdig.utenlandsk.poststed.api.AdresseDataFetchers
import no.nav.sykdig.utenlandsk.services.*
import org.apache.kafka.clients.producer.Producer

fun main() {
    val env = Environment()
    embeddedServer(
            Netty,
            configure = {
                connector { port = env.applicationPort }
                shutdownGracePeriod = 10_000
                shutdownTimeout = 20_000
            },
        ) {
            module(env)
        }
        .start(wait = true)
}

fun Application.module(env: Environment) {
    configureDependencies(env)
    configureHttpClients()
    configureServices()

    val db: Database by dependencies
    db.flyway.migrate()
    val jobs = startBackgroundJobs()
    val registry: PrometheusMeterRegistry by dependencies
    val api: GraphQLApi by dependencies
    val security: OppgaveSecurityService by dependencies
    val nasjonal: NasjonalOppgaveService by dependencies
    val sykDig: SykDigOppgaveService by dependencies
    val saf: SafClient by dependencies
    val jwks =
        JwkProviderBuilder(URI.create(env.jwkKeysUrl).toURL())
            .cached(10, Duration.ofHours(24))
            .rateLimited(10, 1, TimeUnit.MINUTES)
            .build()

    configureServer(
        jwks,
        env.jwtIssuer,
        env.azureAppClientId,
        registry,
        api,
        healthy = { jobs.all { it.isActive } && db.isHealthy() },
    ) {
        documentRoutes(security, nasjonal, sykDig, saf)
    }
}

private fun Application.configureDependencies(env: Environment) {
    dependencies {
        provide<Environment> { env }
        provide<Database> { Database(env.databaseUrl, env.databaseUsername, env.databasePassword) }
        provide<PrometheusMeterRegistry> {
            PrometheusMeterRegistry(PrometheusConfig.DEFAULT)
        } cleanup { it.close() }
        provide(MetricRegister::class)
        provide<Producer<String, ReceivedSykmelding>> { env.kafka.producer() }
        provide<Producer<String, CreateSykmeldingKafkaMessage>> { env.kafka.producer() }
        provide<SykmeldingProducer> { SykmeldingProducer(resolve(), env.appName, env.namespace) }
    }
}

private fun Application.configureServices() {
    val env: Environment by dependencies
    dependencies {
        provide(OppgaveRepository::class)
        provide(JournalpostSykmeldingRepository::class)
        provide(PoststedRepository::class)
        provide(NasjonalOppgaveRepository::class)
        provide(NasjonalSykmeldingRepository::class)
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
        provide(NasjonalKafkaService::class)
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
        provide<MottaOppgaverFraKafka> {
            MottaOppgaverFraKafka(env.cluster, resolve(), resolve(), resolve(), resolve())
        }
        provide(NasjonalOppgaveListener::class)
        provide(OppgaveListener::class)
        provide(SykDigOppgaveListener::class)
        provide(PoststedCronJob::class)
    }
}

private fun Application.startBackgroundJobs(): List<kotlinx.coroutines.Job> {
    val env: Environment by dependencies
    val nasjonal: NasjonalOppgaveListener by dependencies
    val oppgave: OppgaveListener by dependencies
    val sykDig: SykDigOppgaveListener by dependencies
    val poststedJob: PoststedCronJob by dependencies
    return listOf(
        startConsumer(
            env.kafka,
            env.smregTopic,
            "smregistrering-backend-consumer",
            "none",
            nasjonal::listen,
        ),
        startConsumer(
            env.kafka,
            env.oppgaveTopic,
            "syk-dig-oppgavelytter-consumer",
            "none",
            oppgave::listen,
        ),
        startConsumer(
            env.kafka,
            SYK_DIG_OPPGAVE_TOPIC,
            "syk-dig-backend-consumer",
            "latest",
            sykDig::listen,
        ),
        launch(Dispatchers.IO) { poststedJob.schedule() },
    )
}
