package no.nav.tsm.modules.nasjonal.services

import no.nav.sykdig.generated.types.Navn
import no.nav.tsm.modules.pdl.client.PdlClient
import no.nav.tsm.modules.pdl.client.graphql.PdlResponse

class PasientNavnService(private val pdlClient: PdlClient) {
    suspend fun getPersonNavn(id: String, callId: String): Navn {
        val pdlResponse = pdlClient.getPerson(id, callId)
        return mapPdlResponseTilPersonNavn(pdlResponse)
    }

    private fun mapPdlResponseTilPersonNavn(pdlResponse: PdlResponse): Navn {
        val navn = pdlResponse.hentPerson!!.navn.first()

        return Navn(
            fornavn = navn.fornavn,
            mellomnavn = navn.mellomnavn,
            etternavn = navn.etternavn,
        )
    }
}
