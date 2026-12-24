package no.nav.tsm.modules.jobs

import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopPreparing
import io.ktor.server.plugins.di.dependencies
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import no.nav.tsm.core.Environment
import no.nav.tsm.core.kafka.SYK_DIG_OPPGAVE_TOPIC
import no.nav.tsm.core.kafka.startConsumer
import no.nav.tsm.ktor.kafka.consumer.onRecord
import no.nav.tsm.modules.nasjonal.domain.PapirSmRegistering
import no.nav.tsm.modules.nasjonal.kafka.NasjonalOppgaveListener
import no.nav.tsm.modules.utenlandsk.kafka.DigitaliseringsoppgaveScanning
import no.nav.tsm.modules.utenlandsk.kafka.MottaOppgaverFraKafka
import no.nav.tsm.modules.utenlandsk.kafka.OppgaveKafkaAivenRecord
import no.nav.tsm.modules.utenlandsk.kafka.OppgaveListener
import no.nav.tsm.modules.utenlandsk.poststed.PoststedCronJob

fun Application.configureJobsModule() {
    val poststedJob: PoststedCronJob by dependencies
    val jobs = startKafkaConsumers() + launch(Dispatchers.IO) { poststedJob.schedule() }
    dependencies { provide<List<Job>> { jobs } }
    monitor.subscribe(ApplicationStopPreparing) { jobs.forEach { it.cancel() } }
}

private fun Application.startKafkaConsumers(): List<Job> {
    val env: Environment by dependencies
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
                    name = env.topics.smreg,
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
                    name = env.topics.oppgave,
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
