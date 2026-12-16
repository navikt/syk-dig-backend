package no.nav.sykdig.utenlandsk.kafka

import no.nav.sykdig.shared.jsonMapper
import org.apache.kafka.clients.consumer.ConsumerRecord
import tools.jackson.module.kotlin.readValue

class SykDigOppgaveListener(val mottaOppgaverFraKafka: MottaOppgaverFraKafka) {
    suspend fun listen(cr: ConsumerRecord<String, String>) {
        mottaOppgaverFraKafka.lagre(jsonMapper.readValue(cr.value()), cr.key())
    }
}
