package no.nav.tsm.modules.nasjonal.kafka

import no.nav.tsm.ktor.logger
import no.nav.tsm.modules.nasjonal.domain.PapirSmRegistering
import no.nav.tsm.modules.nasjonal.services.NasjonalDbService
import no.nav.tsm.modules.nasjonal.services.NasjonalOppgaveService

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
