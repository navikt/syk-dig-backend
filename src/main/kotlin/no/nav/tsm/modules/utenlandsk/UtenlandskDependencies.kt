package no.nav.tsm.modules.utenlandsk

import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.plugins.di.resolve
import no.nav.tsm.core.Environment
import no.nav.tsm.modules.utenlandsk.api.JournalpostDataFetcher
import no.nav.tsm.modules.utenlandsk.api.UtenlandskOppgaveDataFetcher
import no.nav.tsm.modules.utenlandsk.db.JournalpostSykmeldingRepository
import no.nav.tsm.modules.utenlandsk.db.OppgaveRepository
import no.nav.tsm.modules.utenlandsk.domain.CreateSykmeldingKafkaMessage
import no.nav.tsm.modules.utenlandsk.kafka.MottaOppgaverFraKafka
import no.nav.tsm.modules.utenlandsk.kafka.OppgaveListener
import no.nav.tsm.modules.utenlandsk.services.*
import org.apache.kafka.clients.producer.Producer

internal fun Application.configureUtenlandskDependencies() {
    val env: Environment by dependencies
    dependencies {
        provide<Producer<String, CreateSykmeldingKafkaMessage>> { env.kafka.producer() }
        provide(OppgaveRepository::class)
        provide(JournalpostSykmeldingRepository::class)
        provide(FerdigstillingService::class)
        provide(SykDigOppgaveService::class)
        provide(RegelvalideringService::class)
        provide(UtenlandskOppgaveService::class)
        provide(SykmeldingService::class)
        provide(JournalpostService::class)
        provide(UtenlandskOppgaveDataFetcher::class)
        provide(JournalpostDataFetcher::class)
        provide<MottaOppgaverFraKafka> {
            MottaOppgaverFraKafka(env.runtime.cluster, resolve(), resolve(), resolve(), resolve())
        }
        provide(OppgaveListener::class)
    }
}
