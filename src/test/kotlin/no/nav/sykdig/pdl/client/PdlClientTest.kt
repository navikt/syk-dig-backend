package no.nav.sykdig.pdl.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import no.nav.sykdig.ServiceEndpoint
import no.nav.sykdig.pdl.PersonService
import no.nav.sykdig.pdl.toFormattedNameString
import no.nav.sykdig.shared.config.DownstreamClient
import no.nav.sykdig.shared.config.configureHttpClient
import no.nav.sykdig.shared.jsonMapper
import no.nav.tsm.ktor.auth.texas.TexasTarget
import no.nav.tsm.ktor.auth.texas.TexasToken
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PdlClientTest {
    @Test
    fun shouldmapToPdlResponse() = runBlocking {
        val json = checkNotNull(javaClass.getResource("/pdl.json")).readText()
        val engine = MockEngine { request ->
            assertEquals("http://pdl/graphql", request.url.toString())
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("Bearer pdl-token", request.headers[HttpHeaders.Authorization])
            assertEquals("SYM", request.headers["TEMA"])
            assertEquals("B229", request.headers["Behandlingsnummer"])
            assertEquals(
                "ident",
                jsonMapper.readTree(request.body.toByteArray()).at("/variables/ident").asString(),
            )
            respond(
                json,
                headers =
                    headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        HttpClient(engine) { configureHttpClient() }
            .use { client ->
                val endpoint =
                    ServiceEndpoint("http://pdl/graphql", TexasTarget.DEV_FSS, "pdl", "pdl-api")
                val pdl = PdlClient(DownstreamClient(client, endpoint) { TexasToken("pdl-token") })
                val pdlResponse = pdl.getPerson("ident", "callId")
                assertEquals("UKONTROVERSIELL", pdlResponse.hentPerson?.navn?.first()?.fornavn)
                val person = PersonService(pdl).mapPdlResponseTilPerson("ident", pdlResponse)
                assertEquals("Ukontroversiell Dans", person.navn.toFormattedNameString())
                assertEquals("7030", person.bostedsadresse?.vegadresse?.postnummer)
            }
    }
}
