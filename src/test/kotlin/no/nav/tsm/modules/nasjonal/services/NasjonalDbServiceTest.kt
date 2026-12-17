package no.nav.tsm.modules.nasjonal.services

import java.util.*
import kotlin.test.assertNotNull
import kotlinx.coroutines.runBlocking
import no.nav.tsm.IntegrationTest
import no.nav.tsm.core.common.Periode
import no.nav.tsm.modules.nasjonal.util.testDataPapirManuellOppgave
import no.nav.tsm.utils.TestHelper.Companion.januar
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class NasjonalDbServiceTest : IntegrationTest() {
    @Test
    fun `oppgave blir lagret`() =
        runBlocking<Unit> {
            nasjonalDbService.saveOppgave(testDataPapirManuellOppgave(123))
            val oppgave = nasjonalDbService.getOppgaveByOppgaveId("123")
            assertNotNull(oppgave)
        }

    @Test
    fun `oppgave som eksisterer blir endret`() = runBlocking {
        nasjonalDbService.saveOppgave(testDataPapirManuellOppgave(123))
        val periode =
            listOf(Periode(1.januar(2023), 24.januar(2023), null, null, null, null, false))
        nasjonalDbService.saveOppgave(testDataPapirManuellOppgave(123, perioder = periode))
        val oppgave = nasjonalDbService.getOppgaveByOppgaveId("123")
        assertEquals(periode, oppgave?.papirSmRegistrering?.perioder)
    }
}
