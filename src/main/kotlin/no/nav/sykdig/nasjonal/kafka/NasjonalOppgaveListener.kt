package no.nav.sykdig.nasjonal.kafka

import no.nav.sykdig.nasjonal.models.PapirSmRegistering
import no.nav.sykdig.nasjonal.services.NasjonalDbService
import no.nav.sykdig.nasjonal.services.NasjonalOppgaveService
import no.nav.tsm.ktor.logger

class NasjonalOppgaveListener(
    private val nasjonalOppgaveService: NasjonalOppgaveService,
    private val nasjonalDbService: NasjonalDbService,
) {
    private val log = logger()

    suspend fun onRecord(oppgaveRecord: PapirSmRegistering) {
        log.info("behandler sykmelding med sykmeldingId: ${oppgaveRecord.sykmeldingId}")
        nasjonalOppgaveService.behandleNasjonalOppgaveFraKafka(oppgaveRecord)
    }

    suspend fun onTombstone(sykmeldingId: String) {
        log.info("Mottatt tombstone for sykmelding med id $sykmeldingId")
        val deletedSykmeldingRows = nasjonalDbService.deleteSykmelding(sykmeldingId)
        val deletedOppgaveRows = nasjonalDbService.deleteOppgave(sykmeldingId)
        if (deletedSykmeldingRows > 0 && deletedOppgaveRows > 0) {
            log.info("Slettet sykmelding med id $sykmeldingId og tilhørende historikk")
        }
    }
}
