package no.nav.sykdig.saf

import no.nav.sykdig.saf.graphql.*
import no.nav.sykdig.shared.applog
import no.nav.sykdig.shared.config.DownstreamClient
import no.nav.sykdig.shared.jsonMapper

class SafJournalpostGraphQlClient(
    private val obo: DownstreamClient,
    private val m2m: DownstreamClient,
) {
    val log = applog()

    suspend fun getJournalpostM2m(journalpostId: String): SafQueryJournalpost {
        val result = m2m.journalpost(journalpostId)
        if (result.journalpost?.tittel == null) log.warn("Tittel is null for $journalpostId")
        return result
    }

    suspend fun getJournalpostNasjonal(journalpostId: String): SafQueryJournalpostNasjonal {
        val data =
            m2m.query(SAF_QUERY_FIND_JOURNALPOST_NASJONAL, mapOf("id" to journalpostId), "/graphql")
        return jsonMapper.treeToValue(data, SafQueryJournalpostNasjonal::class.java)
    }

    suspend fun getJournalpost(journalpostId: String): SafQueryJournalpost =
        obo.journalpost(journalpostId)

    private suspend fun DownstreamClient.journalpost(id: String): SafQueryJournalpost {
        val data = query(SAF_QUERY_FIND_JOURNALPOST, mapOf("id" to id), "/graphql")
        return jsonMapper.treeToValue(data, SafQueryJournalpost::class.java)
    }

    fun erFerdigstilt(safQueryJournalpost: SafQueryJournalpost): Boolean {
        try {
            val journalstatus = safQueryJournalpost.journalpost?.journalstatus

            return journalstatus?.let {
                it == Journalstatus.JOURNALFOERT || it == Journalstatus.FERDIGSTILT
            } ?: false
        } catch (e: Exception) {
            log.error("Noe gikk galt ved kall til SAF", e)
            throw e
        }
    }

    fun getAvsenderMottar(safQueryJournalpost: SafQueryJournalpost): AvsenderMottaker? {
        try {
            return safQueryJournalpost.journalpost?.avsenderMottaker
        } catch (exception: Exception) {
            log.error("Noe gikk galt ved kall til SAF", exception)
            throw exception
        }
    }
}
