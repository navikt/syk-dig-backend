package no.nav.sykdig.dokarkiv.api

import no.nav.sykdig.dokarkiv.DocumentService
import no.nav.sykdig.generated.types.Document
import no.nav.sykdig.tilgangskontroll.OppgaveSecurityService
import no.nav.sykdig.tilgangskontroll.requireAccess

class DocumentMutation(
    private val documentService: DocumentService,
    private val security: OppgaveSecurityService,
) {
    suspend fun oppdaterDokumentTittel(
        oppgaveId: String,
        dokumentInfoId: String,
        tittel: String,
    ): Document {
        requireAccess(security.hasAccessToOppgave(oppgaveId))
        documentService.updateDocumentTitle(oppgaveId, dokumentInfoId, tittel)
        return Document(dokumentInfoId = dokumentInfoId, tittel = tittel)
    }
}
