package no.nav.tsm.modules.pdl.client

import io.ktor.client.request.header
import no.nav.tsm.core.http.DownstreamClient
import no.nav.tsm.core.utils.applog
import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.core.utils.securelog
import no.nav.tsm.modules.pdl.client.graphql.PDL_QUERY
import no.nav.tsm.modules.pdl.client.graphql.PdlResponse

class PdlClient(private val client: DownstreamClient) {
    val log = applog()
    val securelog = securelog()

    suspend fun getPerson(id: String, callId: String): PdlResponse {
        val data =
            client.query(PDL_QUERY, mapOf("ident" to id)) {
                header("TEMA", "SYM")
                header("Behandlingsnummer", "B229")
            }
        val pdlResponse = jsonMapper.treeToValue(data, PdlResponse::class.java)

        if (pdlResponse.hentPerson == null) {
            log.error("Fant ikke person i PDL $callId")
            securelog.info(("Fant ikke person i PDL $callId, fnr: $id"))
            throw RuntimeException("Fant ikke person i PDL")
        }

        if (pdlResponse.hentPerson.navn.isEmpty()) {
            log.error("Fant ikke navn for person i PDL $callId")
            securelog.info(("Fant ikke navn for person i PDL $callId, fnr: $id"))
            throw RuntimeException("Fant ikke navn for person i PDL")
        }
        if (
            pdlResponse.identer == null ||
                pdlResponse.identer.identer.firstOrNull { it.gruppe == "AKTORID" } == null
        ) {
            log.error("Fant ikke aktørid for person i PDL $callId")
            securelog.info(("Fant ikke aktørid for person i PDL $callId, fnr: $id"))
            throw RuntimeException("Fant ikke aktørid for person i PDL")
        }

        log.info("Hentet person for callId: $callId")
        return pdlResponse
    }
}
