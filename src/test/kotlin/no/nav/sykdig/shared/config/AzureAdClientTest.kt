package no.nav.sykdig.shared.config

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Test

class AzureAdClientTest {
    @Test
    fun `token exchanges separate application and delegated tokens by scope and user`() =
        runBlocking {
            val engine = MockEngine { request ->
                assertTrue(request.headers[HttpHeaders.Authorization]?.startsWith("Basic ") == true)
                val form = parseQueryString(request.body.toByteArray().decodeToString())
                val assertion = form["assertion"]
                if (assertion == null) {
                    assertEquals("client_credentials", form["grant_type"])
                } else {
                    assertEquals("urn:ietf:params:oauth:grant-type:jwt-bearer", form["grant_type"])
                    assertEquals("on_behalf_of", form["requested_token_use"])
                }
                respond(
                    """{"access_token":"${form["scope"]}:${assertion ?: "app"}","expires_in":3600,"token_type":"Bearer"}""",
                    headers =
                        headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
            HttpClient(engine) { configureHttpClient() }
                .use { http ->
                    val azure =
                        AzureAdClient(
                            http,
                            "https://issuer.invalid/token",
                            "syk-dig-backend",
                            UUID.randomUUID().toString(),
                        )
                    assertFailsWith<IllegalStateException> { azure.onBehalfOf("saf") }
                    assertEquals("saf:app", azure.clientCredentials("saf"))
                    for (id in listOf("first", "second")) {
                        withContext(RequestUser(id, id, emptySet(), id)) {
                            assertEquals("saf:$id", azure.onBehalfOf("saf"))
                            assertEquals("oppgave:$id", azure.onBehalfOf("oppgave"))
                            assertEquals("saf:$id", azure.onBehalfOf("saf"))
                            assertEquals("saf:app", azure.clientCredentials("saf"))
                        }
                    }
                    assertEquals(5, engine.requestHistory.size)
                }
        }
}
