package no.nav.tsm.core.http

import io.ktor.callid.KtorCallIdContextElement
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondOk
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.header
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.withContext
import no.nav.tsm.core.Environment
import no.nav.tsm.core.ServiceEndpoint
import no.nav.tsm.core.auth.RequestUser
import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.ktor.auth.texas.TexasConfiguration
import no.nav.tsm.ktor.auth.texas.TexasTarget
import no.nav.tsm.plugins.configureDependencies
import org.junit.jupiter.api.Test

class DownstreamClientFactoryTest {
    private val texasConfig = TexasConfiguration("http://texas/token", "http://texas/introspect")
    private val exchange = "http://texas/exchange"
    private val saf = ServiceEndpoint("http://saf", TexasTarget.DEV_FSS, "team", "saf")
    private val oppgave = ServiceEndpoint("http://oppgave", TexasTarget.PROD_FSS, "team", "oppgave")
    private val regler = ServiceEndpoint("http://regler", TexasTarget.DEV, "team", "regler")

    private suspend fun ApplicationTestBuilder.clients(
        engine: MockEngine
    ): DownstreamClientFactory {
        application {
            dependencies {
                provide<HttpClient> { HttpClient(engine) }
                provide<Environment> {
                    mockk {
                        every { texas } returns texasConfig
                        every { tokenExchangeEndpoint } returns exchange
                    }
                }
            }
            configureDependencies()
        }
        startApplication()
        return application.dependencies.resolve()
    }

    private suspend fun DownstreamClient.assertToken(expected: String) {
        val headers = request(HttpMethod.Get).call.request.headers
        val authorization = headers.getAll(HttpHeaders.Authorization)?.single()
        assertEquals(listOf("Bearer", expected), authorization?.split(' ', limit = 2))
    }

    @Test
    fun `Texas keeps application tokens separate from delegated tokens by scope and user`() =
        testApplication {
            val engine = MockEngine { request ->
                if (request.url.host != "texas") return@MockEngine respondOk()
                assertEquals(HttpMethod.Post, request.method)
                assertNull(request.headers[HttpHeaders.Authorization])
                val body = jsonMapper.readTree(request.body.toByteArray())
                assertEquals("entra_id", body.required("identity_provider").asString())
                val target = body.required("target").asString()
                val user = body.get("user_token")?.asString()
                assertEquals(
                    if (user == null) texasConfig.tokenEndpoint else exchange,
                    request.url.toString(),
                )
                respond(
                    """{"access_token":"$target:${user ?: "app"}","expires_in":3600,"token_type":"Bearer"}""",
                    headers =
                        headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
            val clients = clients(engine)
            val safObo = clients.obo(saf)
            val safM2m = clients.m2m(saf)
            val oppgaveObo = clients.obo(oppgave)
            assertFailsWith<IllegalStateException> { safObo.request(HttpMethod.Get) }
            clients.m2m(regler).assertToken("api://dev-gcp.team.regler/.default:app")
            for (id in listOf("first", "second")) {
                withContext(RequestUser("$id@example.org", "ident-$id", emptySet(), id)) {
                    safObo.assertToken("api://dev-fss.team.saf/.default:$id")
                    oppgaveObo.assertToken("api://prod-fss.team.oppgave/.default:$id")
                    safM2m.assertToken("api://dev-fss.team.saf/.default:app")
                }
            }
        }

    @Test
    fun `call ID propagation skips Texas and preserves explicit downstream correlation IDs`() =
        testApplication {
            val engine = MockEngine { request ->
                if (request.url.toString() != exchange) return@MockEngine respondOk()
                assertNull(request.headers["Nav-CallId"])
                respond(
                    """{"access_token":"exchanged","expires_in":3600}""",
                    headers =
                        headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
            val client = clients(engine).obo(saf)
            val user = RequestUser("user", "ident", emptySet(), "user")
            withContext(user + KtorCallIdContextElement("request-id")) {
                val request = client.request(HttpMethod.Get).call.request
                assertEquals(listOf("request-id"), request.headers.getAll("Nav-CallId"))
                for (name in listOf("Nav-Callid", "Nav-Call-Id", "X-Correlation-ID", "requestId")) {
                    val explicit = client.request(HttpMethod.Get) { header(name, "explicit") }
                    val headers = explicit.call.request.headers
                    assertEquals(listOf("explicit"), headers.getAll(name))
                    if (!name.equals("Nav-CallId", ignoreCase = true)) {
                        assertNull(headers["Nav-CallId"])
                    }
                }
            }
        }

    @Test
    fun `failed exchange never falls back to an application token`() = testApplication {
        val engine = MockEngine { respond("denied", HttpStatusCode.Forbidden) }
        val client = clients(engine).obo(oppgave)
        withContext(RequestUser("user", "user", emptySet(), "user")) {
            assertFailsWith<IllegalStateException> { client.request(HttpMethod.Get) }
        }
        assertEquals(exchange, engine.requestHistory.single().url.toString())
    }

    @Test
    fun `empty application and expired delegated tokens never reach the downstream API`() =
        testApplication {
            val engine = MockEngine { request ->
                val response =
                    if (request.url.toString() == exchange) {
                        """{"access_token":"expired","expires_in":0}"""
                    } else {
                        """{"access_token":"","expires_in":3600,"token_type":"Bearer"}"""
                    }
                respond(
                    response,
                    headers =
                        headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
            val clients = clients(engine)
            assertFailsWith<IllegalStateException> { clients.m2m(saf).request(HttpMethod.Get) }
            withContext(RequestUser("user", "ident", emptySet(), "user")) {
                assertFailsWith<IllegalStateException> { clients.obo(saf).request(HttpMethod.Get) }
            }
            assertEquals(
                listOf(texasConfig.tokenEndpoint, exchange),
                engine.requestHistory.map { it.url.toString() },
            )
        }
}
