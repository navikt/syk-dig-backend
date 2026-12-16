package no.nav.sykdig.shared.config

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import no.nav.sykdig.ServiceEndpoint
import no.nav.sykdig.shared.jsonMapper
import no.nav.tsm.ktor.auth.texas.Texas
import no.nav.tsm.ktor.auth.texas.TexasConfiguration
import no.nav.tsm.ktor.auth.texas.TexasTarget
import org.junit.jupiter.api.Test

class EntraTokensTest {
    private val config = TexasConfiguration("http://texas/token", "http://texas/introspect")
    private val exchange = "http://texas/exchange"
    private val saf = ServiceEndpoint("http://saf", TexasTarget.DEV_FSS, "team", "saf")
    private val oppgave = ServiceEndpoint("http://oppgave", TexasTarget.PROD_FSS, "team", "oppgave")
    private val regler = ServiceEndpoint("http://regler", TexasTarget.DEV, "team", "regler")

    @Test
    fun `Texas keeps application tokens separate from delegated tokens by scope and user`() =
        runBlocking {
            val engine = MockEngine { request ->
                assertEquals(HttpMethod.Post, request.method)
                assertNull(request.headers[HttpHeaders.Authorization])
                val body = jsonMapper.readTree(request.body.toByteArray())
                assertEquals("entra_id", body.required("identity_provider").asString())
                val target = body.required("target").asString()
                val user = body.get("user_token")?.asString()
                assertEquals(
                    if (user == null) config.tokenEndpoint else exchange,
                    request.url.toString(),
                )
                respond(
                    """{"access_token":"$target:${user ?: "app"}","expires_in":3600,"token_type":"Bearer"}""",
                    headers =
                        headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
            HttpClient(engine).use { base ->
                base
                    .config { configureHttpClient() }
                    .use { http ->
                        val tokens = EntraTokens(Texas(base, config), http, exchange)
                        assertFailsWith<IllegalStateException> { tokens.onBehalfOf(saf) }
                        assertEquals(
                            "api://dev-gcp.team.regler/.default:app",
                            tokens.application(regler),
                        )
                        for (id in listOf("first", "second")) {
                            withContext(RequestUser(id, id, emptySet(), id)) {
                                assertEquals(
                                    "api://dev-fss.team.saf/.default:$id",
                                    tokens.onBehalfOf(saf),
                                )
                                assertEquals(
                                    "api://prod-fss.team.oppgave/.default:$id",
                                    tokens.onBehalfOf(oppgave),
                                )
                                assertEquals(
                                    "api://dev-fss.team.saf/.default:app",
                                    tokens.application(saf),
                                )
                            }
                        }
                    }
            }
        }

    @Test
    fun `failed exchange never falls back to an application token`() = runBlocking {
        val engine = MockEngine { respond("denied", HttpStatusCode.Forbidden) }
        HttpClient(engine) { configureHttpClient() }
            .use { http ->
                val tokens = EntraTokens(Texas(http, config), http, exchange)
                withContext(RequestUser("user", "user", emptySet(), "user")) {
                    assertFailsWith<IllegalStateException> { tokens.onBehalfOf(oppgave) }
                }
                assertEquals(exchange, engine.requestHistory.single().url.toString())
            }
    }
}
