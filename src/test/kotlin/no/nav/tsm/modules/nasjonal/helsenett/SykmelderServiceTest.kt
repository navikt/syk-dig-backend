package no.nav.tsm.modules.nasjonal.helsenett

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import no.nav.tsm.core.exceptions.SykmelderNotFoundException
import no.nav.tsm.modules.nasjonal.domain.Godkjenning
import no.nav.tsm.modules.nasjonal.domain.Kode
import no.nav.tsm.modules.nasjonal.helsenett.client.HelsenettClient
import no.nav.tsm.modules.nasjonal.helsenett.client.SmtssClient
import no.nav.tsm.modules.pdl.Navn
import no.nav.tsm.modules.pdl.Person
import no.nav.tsm.modules.pdl.PersonService
import org.amshove.kluent.internal.assertFailsWith
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SykmelderServiceTest {
    private val helsenettClient = mockk<HelsenettClient>()
    private val personService = mockk<PersonService>()
    private val smtssClient = mockk<SmtssClient>()
    private val sykmelderService = SykmelderService(helsenettClient, personService, smtssClient)

    @Test
    fun `get sykmelder happy case`() {
        val hprNummer = "123456789"
        val fnr = "12345678910"
        val fornavn = "Ola"
        val mellomnavn = "Mellomnavn"
        val etternavn = "Normann"

        val expectedPerson =
            Person(
                fnr = fnr,
                navn = Navn(fornavn, mellomnavn, etternavn),
                aktorId = fnr,
                bostedsadresse = null,
                oppholdsadresse = null,
                fodselsdato = null,
            )

        val expectedBehandler =
            Behandler(
                godkjenninger = listOf(Godkjenning(Kode(true, 1, null), Kode(true, 1, null))),
                fnr = fnr,
                fornavn = fornavn,
                mellomnavn = mellomnavn,
                etternavn = etternavn,
            )

        coEvery { personService.getPerson(any(), any()) } returns expectedPerson
        coEvery { helsenettClient.getBehandler(hprNummer, "callid") } returns expectedBehandler

        val sykmelder = runBlocking { sykmelderService.getSykmelder(hprNummer, "callid") }

        assertEquals(hprNummer, sykmelder.hprNummer)
        assertEquals(fnr, sykmelder.fnr)
        assertEquals(fornavn, sykmelder.fornavn)
        assertEquals(mellomnavn, sykmelder.mellomnavn)
        assertEquals(etternavn, sykmelder.etternavn)

        coVerify { personService.getPerson(any(), any()) }
        coVerify { helsenettClient.getBehandler(hprNummer, "callid") }
    }

    @Test
    fun `get sykmelder does not exists in hpr`() {
        val hprNummer = "123456789"
        val fnr = "1234567"
        val fornavn = "Ola"
        val mellomnavn = "Mellomnavn"
        val etternavn = "Normann"

        val expectedPerson =
            Person(
                fnr = fnr,
                navn = Navn(fornavn, mellomnavn, etternavn),
                aktorId = fnr,
                bostedsadresse = null,
                oppholdsadresse = null,
                fodselsdato = null,
            )

        coEvery { personService.getPerson(any(), any()) } returns expectedPerson
        coEvery { helsenettClient.getBehandler(hprNummer, "callid") } throws
            SykmelderNotFoundException("Kunne ikke hente fnr for hpr $hprNummer")

        val exception = runBlocking {
            assertFailsWith<SykmelderNotFoundException> {
                sykmelderService.getSykmelder(hprNummer, "callid")
            }
        }
        assertEquals("Kunne ikke hente fnr for hpr $hprNummer", exception.message)
    }
}
