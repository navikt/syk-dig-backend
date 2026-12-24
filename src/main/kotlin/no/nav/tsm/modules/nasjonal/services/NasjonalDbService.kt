package no.nav.tsm.modules.nasjonal.services

import java.time.OffsetDateTime
import java.time.ZoneOffset
import no.nav.tsm.core.common.ReceivedSykmelding
import no.nav.tsm.core.common.SporsmalSvar
import no.nav.tsm.core.utils.applog
import no.nav.tsm.core.utils.securelog
import no.nav.tsm.modules.nasjonal.db.NasjonalOppgaveRepository
import no.nav.tsm.modules.nasjonal.db.NasjonalSykmeldingRepository
import no.nav.tsm.modules.nasjonal.db.models.NasjonalManuellOppgaveDAO
import no.nav.tsm.modules.nasjonal.domain.PapirManuellOppgave
import no.nav.tsm.modules.nasjonal.domain.SmRegistreringManuell
import no.nav.tsm.modules.nasjonal.domain.Veileder
import no.nav.tsm.modules.nasjonal.mapping.isValidOppgaveId
import no.nav.tsm.modules.nasjonal.mapping.mapToDaoOppgave
import no.nav.tsm.modules.nasjonal.mapping.mapToDaoSykmelding
import no.nav.tsm.modules.nasjonal.mapping.mapToUpdatedPapirSmRegistrering

class NasjonalDbService(
    private val nasjonalOppgaveRepository: NasjonalOppgaveRepository,
    private val nasjonalSykmeldingRepository: NasjonalSykmeldingRepository,
) {

    val log = applog()
    val securelog = securelog()

    suspend fun saveOppgave(
        papirManuellOppgave: PapirManuellOppgave,
        ferdigstilt: Boolean = false,
    ): NasjonalManuellOppgaveDAO {
        val eksisterendeOppgave =
            nasjonalOppgaveRepository.findBySykmeldingId(papirManuellOppgave.sykmeldingId)
        securelog.info(
            "Henter oppgave med sykmeldingId=${papirManuellOppgave.sykmeldingId}. Funnet: $eksisterendeOppgave"
        )
        return if (eksisterendeOppgave != null) {
            log.info(
                "Oppdaterer oppgave med sykmeldingId=${papirManuellOppgave.sykmeldingId}, database-id=${eksisterendeOppgave.id}"
            )
            nasjonalOppgaveRepository.save(
                mapToDaoOppgave(papirManuellOppgave, eksisterendeOppgave.id, ferdigstilt)
            )
        } else {
            val nyOppgave =
                nasjonalOppgaveRepository.save(
                    mapToDaoOppgave(papirManuellOppgave, null, ferdigstilt)
                )
            log.info(
                "Lagret ny oppgave med sykmeldingId=${nyOppgave.sykmeldingId}, database-id=${nyOppgave.id}"
            )
            securelog.info("Detaljer om lagret oppgave: $nyOppgave")

            nyOppgave
        }
    }

    suspend fun saveSykmelding(receivedSykmelding: ReceivedSykmelding, veileder: Veileder) {
        val dao = mapToDaoSykmelding(receivedSykmelding, veileder)
        nasjonalSykmeldingRepository.save(dao)
    }

    suspend fun updateOppgave(
        sykmeldingId: String,
        utfall: String,
        ferdigstiltAv: String,
        avvisningsgrunn: String?,
        smRegistreringManuell: SmRegistreringManuell?,
        utdypendeOpplysninger: Map<String, Map<String, SporsmalSvar>>?,
    ): NasjonalManuellOppgaveDAO? {
        val existingOppgave = nasjonalOppgaveRepository.findBySykmeldingId(sykmeldingId)

        if (existingOppgave == null) {
            log.info("Sykmelding $sykmeldingId not found")
            return null
        }

        val updatedOppgave =
            existingOppgave.copy(
                utfall = utfall,
                ferdigstiltAv = ferdigstiltAv,
                avvisningsgrunn = avvisningsgrunn,
                datoFerdigstilt = OffsetDateTime.now(ZoneOffset.UTC),
                ferdigstilt = true,
                papirSmRegistrering =
                    mapToUpdatedPapirSmRegistrering(
                        existingOppgave,
                        smRegistreringManuell,
                        utdypendeOpplysninger,
                    ),
            )

        securelog.info(
            "Lagret oppgave med sykmeldingId ${updatedOppgave.sykmeldingId} og med database id ${updatedOppgave.id} som dette objektet: $updatedOppgave"
        )
        return nasjonalOppgaveRepository.save(updatedOppgave)
    }

    suspend fun getOppgaveByOppgaveId(oppgaveId: String): NasjonalManuellOppgaveDAO? {
        if (!isValidOppgaveId(oppgaveId))
            throw IllegalArgumentException(
                "Invalid oppgaveId does not contain only alphanumerical characters. oppgaveId: $oppgaveId"
            )
        log.info(
            "papirsykmelding: henter sykmelding med oppgaveId $oppgaveId fra nasjonal_manuelloppgave tabell"
        )
        val oppgave = nasjonalOppgaveRepository.findByOppgaveId(oppgaveId.toInt()) ?: return null
        log.info("Hentet oppgave med oppgaveId $oppgaveId")
        securelog.info("hentet nasjonalOppgave fra db $oppgave")
        return oppgave
    }

    suspend fun getOppgaveBySykmeldingId(sykmeldingId: String): NasjonalManuellOppgaveDAO? {
        log.info(
            "papirsykmelding: henter sykmelding med sykmeldingId $sykmeldingId fra nasjonal_manuelloppgave tabell"
        )
        val oppgave = nasjonalOppgaveRepository.findBySykmeldingId(sykmeldingId) ?: return null
        log.info("Hentet oppgave med sykmeldingId $sykmeldingId")
        securelog.info("hentet nasjonalOppgave fra db $oppgave")
        return oppgave
    }

    suspend fun deleteOppgave(sykmeldingId: String): Int {
        return nasjonalOppgaveRepository.deleteBySykmeldingId(sykmeldingId)
    }

    suspend fun deleteSykmelding(sykmeldingId: String): Int {
        return nasjonalSykmeldingRepository.deleteBySykmeldingId(sykmeldingId)
    }
}
