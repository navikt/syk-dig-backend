package no.nav.tsm.modules.utenlandsk.poststed

import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import no.nav.tsm.core.utils.applog
import no.nav.tsm.modules.utenlandsk.db.PoststedRepository
import no.nav.tsm.modules.utenlandsk.poststed.client.KodeverkClient

class PoststedCronJob(
    val leaderElection: LeaderElection,
    val kodeverkClient: KodeverkClient,
    val poststedRepository: PoststedRepository,
) {
    val log = applog()

    suspend fun schedule() {
        val zone = ZoneId.of("Europe/Oslo")
        while (coroutineContext.isActive) {
            val now = ZonedDateTime.now(zone)
            val today = now.toLocalDate().atTime(6, 0).atZone(zone)
            val next = if (now.isBefore(today)) today else today.plusDays(1)
            delay(Duration.between(now, next).toMillis() + 1)
            try {
                run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.error("Feil ved oppdatering av poststed", e)
            }
        }
    }

    suspend fun run() {
        if (leaderElection.isLeader()) {
            val callId = UUID.randomUUID()
            log.info("Oppdaterer database med postnummer og poststed, $callId")
            val postInformasjonListe = kodeverkClient.hentKodeverk(callId)
            poststedRepository.oppdaterPoststed(postInformasjonListe, callId)
            log.info("Ferdig med å oppdatere poststed i database, $callId")
        } else {
            log.info("Kjører ikke poststed-oppdatering siden denne podden ikke er leader")
        }
    }
}
