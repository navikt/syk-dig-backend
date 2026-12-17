package no.nav.tsm.modules.utenlandsk.services

import no.nav.tsm.modules.utenlandsk.db.JournalpostSykmeldingRepository
import no.nav.tsm.modules.utenlandsk.domain.CreateSykmeldingKafkaMessage
import no.nav.tsm.modules.utenlandsk.domain.JournalpostMetadata
import no.nav.tsm.modules.utenlandsk.domain.Metadata
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.clients.producer.ProducerRecord
import org.slf4j.LoggerFactory

class SykmeldingService(
    private val sykmeldingKafkaProducer: Producer<String, CreateSykmeldingKafkaMessage>,
    private val journalpostSykmeldingRepository: JournalpostSykmeldingRepository,
) {
    companion object {
        private const val sykmeldingTopic = "teamsykmelding.opprett-sykmelding"
        private val log = LoggerFactory.getLogger(this::class.java)
    }

    suspend fun createSykmelding(journalpostId: String, tema: String) {
        try {
            val journalpostSykmelding =
                journalpostSykmeldingRepository.getJournalpostSykmelding(journalpostId)

            if (journalpostSykmelding == null) {
                val createSykmeldingKafkaMessage =
                    CreateSykmeldingKafkaMessage(
                        metadata = Metadata(),
                        data = JournalpostMetadata(journalpostId, tema),
                    )

                sykmeldingKafkaProducer
                    .send(
                        ProducerRecord(sykmeldingTopic, journalpostId, createSykmeldingKafkaMessage)
                    )
                    .get()
                log.info(
                    "Sykmelding sendt to kafka topic $sykmeldingTopic journalpost id $journalpostId"
                )
            } else {
                log.info("Sykmelding already created for journalpost id $journalpostId")
            }
        } catch (exception: Exception) {
            log.error("Failed to produce create sykmelding to topic", exception)
            throw exception
        }
    }
}
