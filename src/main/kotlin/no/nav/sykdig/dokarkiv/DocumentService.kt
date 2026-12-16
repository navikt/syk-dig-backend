package no.nav.sykdig.dokarkiv

import no.nav.sykdig.shared.Database
import no.nav.sykdig.shared.applog
import no.nav.sykdig.shared.exceptions.NoOppgaveException
import no.nav.sykdig.utenlandsk.db.OppgaveRepository

class DocumentService(
    private val oppgaveRepository: OppgaveRepository,
    private val dokarkivClient: DokarkivClient,
    private val db: Database,
) {
    val log = applog()

    suspend fun updateDocumentTitle(oppgaveId: String, dokumentInfoId: String, tittel: String) =
        db.transaction {
            val oppgave =
                oppgaveRepository.getOppgave(oppgaveId)
                    ?: throw NoOppgaveException("Fant ikke oppgave $oppgaveId")
            val journalpostId = oppgave.journalpostId
            val document =
                oppgave.dokumenter.firstOrNull { it.dokumentInfoId == dokumentInfoId }
                    ?: throw NoOppgaveException("Fant ikke dokument $dokumentInfoId")

            if (document.tittel == tittel) {
                log.info("Dokumentet har lik tittel, oppdaterer ikke")
            } else {
                log.info("Oppdaterer tittel fra ${document.tittel} til $tittel")
                val oppdatertDokumenter =
                    oppgave.dokumenter.map {
                        if (it.dokumentInfoId == dokumentInfoId) {
                            it.copy(tittel = tittel)
                        } else {
                            it
                        }
                    }
                oppgaveRepository.updateDocuments(oppgaveId, oppdatertDokumenter)
                dokarkivClient.updateDocument(
                    journalpostid = journalpostId,
                    documentId = dokumentInfoId,
                    tittel = tittel,
                )
            }
        }
}
