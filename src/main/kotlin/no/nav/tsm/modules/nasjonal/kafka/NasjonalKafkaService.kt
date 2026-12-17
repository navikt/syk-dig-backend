package no.nav.tsm.modules.nasjonal.kafka

import no.nav.tsm.core.common.ReceivedSykmelding
import no.nav.tsm.core.kafka.OK_SYKMELDING_TOPIC
import no.nav.tsm.core.kafka.SykmeldingProducer
import no.nav.tsm.core.utils.applog
import no.nav.tsm.core.utils.securelog

class NasjonalKafkaService(private val sykmeldingOKProducer: SykmeldingProducer) {
    val log = applog()
    val securelog = securelog()

    fun sendSykmeldingToKafka(receivedSykmelding: ReceivedSykmelding) {
        try {

            sykmeldingOKProducer.send(receivedSykmelding)
            log.info(
                "Sykmelding sendt to kafka topic {} sykmelding id {}",
                OK_SYKMELDING_TOPIC,
                receivedSykmelding.sykmelding.id,
            )
        } catch (exception: Exception) {
            log.error(
                "failed to send sykmelding to kafka result for sykmeldingId: {}",
                receivedSykmelding.sykmelding.id,
            )
            throw exception
        }
    }
}
