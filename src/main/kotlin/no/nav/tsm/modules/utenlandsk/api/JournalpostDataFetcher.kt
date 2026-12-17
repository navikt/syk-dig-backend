package no.nav.tsm.modules.utenlandsk.api

import no.nav.sykdig.generated.types.JournalpostResult
import no.nav.sykdig.generated.types.JournalpostStatus
import no.nav.sykdig.generated.types.JournalpostStatusEnum
import no.nav.tsm.core.utils.applog
import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.core.utils.securelog
import no.nav.tsm.modules.saf.SafJournalpostGraphQlClient
import no.nav.tsm.modules.saf.graphql.Journalposttype
import no.nav.tsm.modules.saf.graphql.SafJournalpost
import no.nav.tsm.modules.tilgangskontroll.OppgaveSecurityService
import no.nav.tsm.modules.tilgangskontroll.requireAccess
import no.nav.tsm.modules.utenlandsk.services.JournalpostService

class JournalpostDataFetcher(
    private val safGraphQlClient: SafJournalpostGraphQlClient,
    private val journalpostService: JournalpostService,
    private val security: OppgaveSecurityService,
) {
    companion object {
        private val securelog = securelog()
        private val log = applog()
    }

    suspend fun getJournalpostById(id: String): JournalpostResult {
        val result = getJournalpostResult(id)
        requireAccess(security.hasAccessToJournalpost(result))
        return result
    }

    private suspend fun getJournalpostResult(id: String): JournalpostResult {
        val trimedJournalpostId = id.trim()
        val journalpost =
            safGraphQlClient.getJournalpost(trimedJournalpostId).journalpost
                ?: return JournalpostStatus(
                    journalpostId = trimedJournalpostId,
                    status = JournalpostStatusEnum.MANGLENDE_JOURNALPOST,
                )
        securelog.info("journalpost from saf: ${jsonMapper.writeValueAsString(journalpost)}")

        if (checkKanalAndJournalforendeEnhet(journalpost)) {
            log.warn(
                "Journalpost med id $trimedJournalpostId har ikke forventet mottakskanal: ${journalpost.kanal} eller avsender ${journalpost.journalfortAvNavn}"
            )
            return JournalpostStatus(
                journalpostId = trimedJournalpostId,
                status = JournalpostStatusEnum.FEIL_KANAL,
            )
        }
        if (journalpostService.isSykmeldingCreated(trimedJournalpostId)) {
            log.info("Sykmelding already created for journalpost id $trimedJournalpostId")
            return JournalpostStatus(
                journalpostId = trimedJournalpostId,
                status = JournalpostStatusEnum.OPPRETTET,
            )
        }

        return journalpostService.getJournalpostResult(journalpost, trimedJournalpostId)
    }

    suspend fun createSykmelding(
        journalpostId: String,
        norsk: Boolean,
        navEnhet: String?,
    ): JournalpostResult {
        val trimedJournalpostId = journalpostId.trim()
        requireAccess(security.hasAccessToJournalpostId(trimedJournalpostId))
        if (journalpostService.isSykmeldingCreated(trimedJournalpostId)) {
            log.info("Sykmelding already created for journalpost id $trimedJournalpostId")
            return JournalpostStatus(
                journalpostId = trimedJournalpostId,
                status = JournalpostStatusEnum.OPPRETTET,
            )
        }
        val journalpost =
            safGraphQlClient.getJournalpost(trimedJournalpostId).journalpost
                ?: return JournalpostStatus(
                    journalpostId = trimedJournalpostId,
                    status = JournalpostStatusEnum.MANGLENDE_JOURNALPOST,
                )
        if (
            journalpost.journalposttype == Journalposttype.N ||
                journalpost.journalposttype == Journalposttype.U
        ) {
            return JournalpostStatus(
                journalpostId = trimedJournalpostId,
                status = JournalpostStatusEnum.FEIL_TYPE,
            )
        }
        if (checkKanalAndJournalforendeEnhet(journalpost)) {
            log.warn(
                "Journalpost med id $trimedJournalpostId har ikke forventet mottakskanal: ${journalpost.kanal} eller avsender ${journalpost.journalfortAvNavn}"
            )
            return JournalpostStatus(
                journalpostId = trimedJournalpostId,
                status = JournalpostStatusEnum.FEIL_KANAL,
            )
        }
        return journalpostService.createSykmeldingFromJournalpost(
            journalpost = journalpost,
            journalpostId = trimedJournalpostId,
            isNorsk = norsk,
            navEnhet = navEnhet,
        )
    }

    private fun checkKanalAndJournalforendeEnhet(journalpost: SafJournalpost): Boolean =
        journalpost.kanal == "HELSENETTET" ||
            (journalpost.journalfortAvNavn ?: "").startsWith("tsm:") ||
            (journalpost.journalfortAvNavn ?: "").startsWith("teamsykmelding:")
}
