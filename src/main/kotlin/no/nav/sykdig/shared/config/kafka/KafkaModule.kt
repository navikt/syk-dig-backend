package no.nav.sykdig.shared.config.kafka

import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.plugins.di.resolve
import kotlinx.coroutines.Job
import no.nav.sykdig.Environment
import no.nav.sykdig.nasjonal.kafka.NasjonalKafkaService
import no.nav.sykdig.nasjonal.kafka.NasjonalOppgaveListener
import no.nav.sykdig.nasjonal.models.PapirSmRegistering
import no.nav.sykdig.shared.ReceivedSykmelding
import no.nav.sykdig.shared.kafka.SykmeldingProducer
import no.nav.sykdig.shared.kafka.startConsumer
import no.nav.sykdig.utenlandsk.kafka.DigitaliseringsoppgaveScanning
import no.nav.sykdig.utenlandsk.kafka.MottaOppgaverFraKafka
import no.nav.sykdig.utenlandsk.kafka.OppgaveKafkaAivenRecord
import no.nav.sykdig.utenlandsk.kafka.OppgaveListener
import no.nav.sykdig.utenlandsk.models.CreateSykmeldingKafkaMessage
import no.nav.tsm.ktor.kafka.consumer.onRecord
import org.apache.kafka.clients.producer.Producer

fun Application.configureKafkaModule(): List<Job> {
    val env: Environment by dependencies
    dependencies {
        provide<Producer<String, ReceivedSykmelding>> { env.kafka.producer() }
        provide<Producer<String, CreateSykmeldingKafkaMessage>> { env.kafka.producer() }
        provide<SykmeldingProducer> { SykmeldingProducer(resolve(), env.appName, env.namespace) }
        provide(NasjonalKafkaService::class)
        provide<MottaOppgaverFraKafka> {
            MottaOppgaverFraKafka(env.cluster, resolve(), resolve(), resolve(), resolve())
        }
        provide(NasjonalOppgaveListener::class)
        provide(OppgaveListener::class)
    }

    val nasjonal: NasjonalOppgaveListener by dependencies
    val oppgave: OppgaveListener by dependencies
    val mottak: MottaOppgaverFraKafka by dependencies
    return listOf(
        startConsumer(
            env.kafka,
            groupId = "smregistrering-backend-consumer",
            autoOffsetReset = "none",
            topic =
                onRecord<PapirSmRegistering>(
                    name = env.smregTopic,
                    onRecord = nasjonal::onRecord,
                    onTombstone = { nasjonal.onTombstone(it.key) },
                ),
        ),
        startConsumer(
            env.kafka,
            groupId = "syk-dig-oppgavelytter-consumer",
            autoOffsetReset = "none",
            topic =
                onRecord<OppgaveKafkaAivenRecord>(
                    name = env.oppgaveTopic,
                    onRecord = oppgave::onRecord,
                    onTombstone = { error("Unexpected tombstone on ${it.topic}") },
                ),
        ),
        startConsumer(
            env.kafka,
            groupId = "syk-dig-backend-consumer",
            autoOffsetReset = "latest",
            topic =
                onRecord<DigitaliseringsoppgaveScanning>(
                    name = SYK_DIG_OPPGAVE_TOPIC,
                    onRecord = { record, meta -> mottak.lagre(record, meta.key) },
                    onTombstone = { error("Unexpected tombstone on ${it.topic}") },
                ),
        ),
    )
}
