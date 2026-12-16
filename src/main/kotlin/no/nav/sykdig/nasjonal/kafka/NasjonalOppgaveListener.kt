package no.nav.sykdig.nasjonal.kafka

import no.nav.sykdig.nasjonal.models.PapirSmRegistering
import no.nav.sykdig.nasjonal.services.NasjonalDbService
import no.nav.sykdig.nasjonal.services.NasjonalOppgaveService
import no.nav.sykdig.shared.applog
import no.nav.sykdig.shared.jsonMapper
import org.apache.kafka.clients.consumer.ConsumerRecord
import tools.jackson.module.kotlin.readValue

class NasjonalOppgaveListener(
    val nasjonalOppgaveService: NasjonalOppgaveService,
    val nasjonalDbService: NasjonalDbService,
) {
    val logger = applog()

    suspend fun listen(cr: ConsumerRecord<String, String>) {
        logger.info("Processing record with key: ${cr.key()}")
        if (cr.value() == null) {
            logger.info("Mottatt tombstone for sykmelding med id ${cr.key()}")
            val deletedSykmeldingRows = nasjonalDbService.deleteSykmelding(cr.key())
            val deletedOppgaveRows = nasjonalDbService.deleteOppgave(cr.key())
            if (deletedSykmeldingRows > 0 && deletedOppgaveRows > 0) {
                logger.info("Slettet sykmelding med id ${cr.key()} og tilhørende historikk")
            }
            return
        }
        val oppgaveRecord: PapirSmRegistering = jsonMapper.readValue(cr.value())
        logger.info("behandler sykmelding med sykmeldingId: ${oppgaveRecord.sykmeldingId}")
        nasjonalOppgaveService.behandleNasjonalOppgaveFraKafka(oppgaveRecord)
    }
}
