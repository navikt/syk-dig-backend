package no.nav.tsm.modules.dokarkiv

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import no.nav.tsm.IntegrationTest
import no.nav.tsm.core.exceptions.NoOppgaveException
import no.nav.tsm.modules.utenlandsk.domain.DokumentDbModel
import no.nav.tsm.modules.utenlandsk.services.createDigitalseringsoppgaveDbModel
import org.junit.jupiter.api.Test

class DocumentServiceTest : IntegrationTest() {
    private val dokarkivClient = mockk<DokarkivClient>(relaxUnitFun = true)
    private val documentService = DocumentService(oppgaveRepository, dokarkivClient, db)
    private val document = DokumentDbModel("1", "gammel-tittel")

    private suspend fun save(vararg documents: DokumentDbModel) {
        oppgaveRepository.lagreOppgave(
            createDigitalseringsoppgaveDbModel(
                oppgaveId = "1",
                journalpostId = "journalpost1",
                dokumenter = documents.toList(),
            )
        )
    }

    @Test
    fun shouldUpdateOneDocument() = runBlocking {
        save(document)
        documentService.updateDocumentTitle("1", "1", "ny-tittel")
        assertEquals(
            listOf(document.copy(tittel = "ny-tittel")),
            oppgaveRepository.getOppgave("1")?.dokumenter,
        )
        coVerify(exactly = 1) { dokarkivClient.updateDocument("journalpost1", "1", "ny-tittel") }
    }

    @Test
    fun shouldUpdateOneOfManyDocuments() = runBlocking {
        val other = DokumentDbModel("2", "annen tittel")
        save(document, other)
        documentService.updateDocumentTitle("1", "2", "ny-tittel")
        assertEquals(
            listOf(document, other.copy(tittel = "ny-tittel")),
            oppgaveRepository.getOppgave("1")?.dokumenter,
        )
        coVerify(exactly = 1) { dokarkivClient.updateDocument("journalpost1", "2", "ny-tittel") }
    }

    @Test
    fun shouldNotUpdateWhenIncorrectId() = runBlocking {
        save(document)
        assertFailsWith<NoOppgaveException> {
            documentService.updateDocumentTitle("1", "5", "ny-tittel")
        }
        assertEquals(listOf(document), oppgaveRepository.getOppgave("1")?.dokumenter)
        coVerify(exactly = 0) { dokarkivClient.updateDocument(any(), any(), any()) }
    }

    @Test
    fun notUpdateWhenTittelIsEqualToOldTittel() = runBlocking {
        save(document)
        documentService.updateDocumentTitle("1", "1", document.tittel)
        assertEquals(listOf(document), oppgaveRepository.getOppgave("1")?.dokumenter)
        coVerify(exactly = 0) { dokarkivClient.updateDocument(any(), any(), any()) }
    }

    @Test
    fun `rolls back title if a suspending Dokarkiv call fails`() = runBlocking {
        save(document)
        coEvery { dokarkivClient.updateDocument(any(), any(), any()) } coAnswers
            {
                delay(1)
                error("Dokarkiv unavailable")
            }
        assertFailsWith<IllegalStateException> {
            documentService.updateDocumentTitle("1", "1", "ny-tittel")
        }
        assertEquals(listOf(document), oppgaveRepository.getOppgave("1")?.dokumenter)
    }
}
