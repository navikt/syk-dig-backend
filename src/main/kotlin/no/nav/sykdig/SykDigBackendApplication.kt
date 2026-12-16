package no.nav.sykdig

import com.auth0.jwk.JwkProviderBuilder
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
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
import no.nav.sykdig.saf.SafJournalpostService
import no.nav.sykdig.shared.Database
import no.nav.sykdig.shared.ReceivedSykmelding
import no.nav.sykdig.shared.config.GraphQLApi
import no.nav.sykdig.shared.config.HttpClients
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

private fun <T : AutoCloseable> Application.manage(resource: T): T {
    monitor.subscribe(ApplicationStopped) { resource.close() }
    return resource
}

fun Application.module(env: Environment) {
    val jwks =
        JwkProviderBuilder(URI.create(env.jwkKeysUrl).toURL())
            .cached(10, Duration.ofHours(24))
            .rateLimited(10, 1, TimeUnit.MINUTES)
            .build()
    val db = manage(Database(env.databaseUrl, env.databaseUsername, env.databasePassword))
    db.flyway.migrate()
    val registry = PrometheusMeterRegistry(PrometheusConfig.DEFAULT)
    monitor.subscribe(ApplicationStopped) { registry.close() }
    val metrics = MetricRegister(registry)
    val clients = manage(HttpClients(env))
    val sykmeldingProducer =
        SykmeldingProducer(
            manage(env.kafka.producer<ReceivedSykmelding>()),
            env.appName,
            env.namespace,
        )
    val createProducer = manage(env.kafka.producer<CreateSykmeldingKafkaMessage>())

    val oppgaver = OppgaveRepository(db)
    val journalposter = JournalpostSykmeldingRepository(db)
    val poststeder = PoststedRepository(db)
    val nasjonalDb =
        NasjonalDbService(NasjonalOppgaveRepository(db), NasjonalSykmeldingRepository(db))
    val person = PersonService(clients.pdl)
    val gosys = GosysService(clients.oppgave, metrics)
    val sykmelder = SykmelderService(clients.helsenett, person, clients.smtss)
    val safJournalpost = SafJournalpostService(clients.safJournalpost)
    val documents = DocumentService(oppgaver, clients.dokarkiv, db)
    val ferdigstilling =
        FerdigstillingService(
            clients.safJournalpost,
            clients.dokarkiv,
            clients.oppgave,
            sykmeldingProducer,
            documents,
        )
    val sykDig = SykDigOppgaveService(oppgaver, ferdigstilling, clients.oppgave, db)
    val utenlandsk =
        UtenlandskOppgaveService(sykDig, gosys, person, metrics, RegelvalideringService(), db)
    val journalpost =
        JournalpostService(
            SykmeldingService(createProducer, journalposter),
            person,
            sykDig,
            journalposter,
            metrics,
            safJournalpost,
            clients.dokarkiv,
        )
    val nasjonalFerdigstilling =
        NasjonalFerdigstillingService(
            journalpost,
            NasjonalSykmeldingMapper(sykmelder, person),
            sykmelder,
            clients.oppgave,
            gosys,
            NasjonalKafkaService(sykmeldingProducer),
            nasjonalDb,
            NasjonalRegelvalideringService(clients.regel),
        )
    val nasjonal =
        NasjonalOppgaveService(clients.saf, nasjonalFerdigstilling, metrics, gosys, nasjonalDb)
    val security =
        OppgaveSecurityService(
            clients.tilgangsmaskin,
            sykDig,
            clients.safJournalpost,
            person,
            nasjonalDb,
            env.korrigeringGroupId,
            env.nasjonalGroupId,
            env.utlandGroupId,
            utenlandsk,
        )
    val api =
        GraphQLApi(
            UtenlandskOppgaveDataFetcher(utenlandsk, security),
            NasjonalOppgaveDataFetcher(
                nasjonalDb,
                nasjonal,
                security,
                PasientNavnService(clients.pdl),
                sykmelder,
            ),
            JournalpostDataFetcher(clients.safJournalpost, journalpost, security),
            DocumentMutation(documents, security),
            AdresseDataFetchers(poststeder),
        )

    val mottak =
        MottaOppgaverFraKafka(env.cluster, oppgaver, metrics, clients.oppgave, safJournalpost)
    val poststedJob = PoststedCronJob(clients.leaderElection, clients.kodeverk, poststeder)
    val jobs =
        listOf(
            startConsumer(
                env.kafka,
                env.smregTopic,
                "smregistrering-backend-consumer",
                "none",
                NasjonalOppgaveListener(nasjonal, nasjonalDb)::listen,
            ),
            startConsumer(
                env.kafka,
                env.oppgaveTopic,
                "syk-dig-oppgavelytter-consumer",
                "none",
                OppgaveListener(mottak)::listen,
            ),
            startConsumer(
                env.kafka,
                SYK_DIG_OPPGAVE_TOPIC,
                "syk-dig-backend-consumer",
                "latest",
                SykDigOppgaveListener(mottak)::listen,
            ),
            launch(Dispatchers.IO) { poststedJob.schedule() },
        )

    configureServer(
        jwks,
        env.jwtIssuer,
        env.azureAppClientId,
        registry,
        api,
        healthy = { jobs.all { it.isActive } && db.isHealthy() },
    ) {
        documentRoutes(security, nasjonal, sykDig, clients.saf)
    }
}
