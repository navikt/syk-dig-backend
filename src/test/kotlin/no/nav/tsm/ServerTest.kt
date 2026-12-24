package no.nav.tsm

import com.auth0.jwk.Jwk
import com.auth0.jwk.JwkProvider
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.callid.KtorCallIdContextElement
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.time.Instant
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.yield
import no.nav.sykdig.generated.types.Navn
import no.nav.tsm.core.Environment
import no.nav.tsm.core.auth.currentUser
import no.nav.tsm.core.db.Database
import no.nav.tsm.core.http.DownstreamClientFactory
import no.nav.tsm.core.initializeEnvironment
import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.modules.dokarkiv.DocumentService
import no.nav.tsm.modules.dokarkiv.configureDokarkivModule
import no.nav.tsm.modules.graphql.configureGraphQLModule
import no.nav.tsm.modules.nasjonal.api.NasjonalOppgaveDataFetcher
import no.nav.tsm.modules.nasjonal.services.NasjonalOppgaveService
import no.nav.tsm.modules.saf.PdfLoadingState
import no.nav.tsm.modules.saf.SafClient
import no.nav.tsm.modules.tilgangskontroll.OppgaveSecurityService
import no.nav.tsm.modules.utenlandsk.api.JournalpostDataFetcher
import no.nav.tsm.modules.utenlandsk.api.UtenlandskOppgaveDataFetcher
import no.nav.tsm.modules.utenlandsk.poststed.api.AdresseDataFetchers
import no.nav.tsm.modules.utenlandsk.services.SykDigOppgaveService
import no.nav.tsm.modules.utenlandsk.services.createDigitalseringsoppgaveDbModel
import no.nav.tsm.plugins.*
import no.nav.tsm.utils.testApplicationConfig
import org.junit.jupiter.api.Test
import org.slf4j.MDC

class ServerTest {
    private val security = mockk<OppgaveSecurityService>()
    private val nasjonal = mockk<NasjonalOppgaveService>()
    private val sykDig = mockk<SykDigOppgaveService>()
    private val saf = mockk<SafClient>()
    private val fetcher = mockk<NasjonalOppgaveDataFetcher>()
    private val database = mockk<Database>(relaxUnitFun = true)
    private val worker = Job()

    private fun ApplicationTestBuilder.server(healthy: Boolean = true) {
        coEvery { database.isHealthy() } returns healthy
        application {
            dependencies {
                provide<Environment> { initializeEnvironment(testApplicationConfig()) }
                provide<Database> { database }
                provide<List<Job>> { listOf(worker) }
                provide<DownstreamClientFactory> { mockk() }
                provide<JwkProvider> { jwks }
                provide<OppgaveSecurityService> { security }
                provide<NasjonalOppgaveService> { nasjonal }
                provide<SykDigOppgaveService> { sykDig }
                provide<SafClient> { saf }
                provide<DocumentService> { mockk() }
                provide<NasjonalOppgaveDataFetcher> { fetcher }
                provide<UtenlandskOppgaveDataFetcher> { mockk() }
                provide<JournalpostDataFetcher> { mockk() }
                provide<AdresseDataFetchers> { mockk() }
            }
            configureMonitoring()
            configureAuthentication()
            configureSerialization()
            configureStatusPages()
            configureDokarkivModule()
            configureGraphQLModule()
        }
    }

    @Test
    fun `probe reports downtime without requiring an authenticated user`() = testApplication {
        server(healthy = false)
        assertEquals(HttpStatusCode.OK, client.get("/internal/health/alive").status)
        coVerify(exactly = 0) { database.isHealthy() }
        assertEquals(HttpStatusCode.ServiceUnavailable, client.get("/internal/health/ready").status)
        val response = client.get("/internal/health")
        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertEquals("DOWN", jsonMapper.readTree(response.bodyAsText()).path("status").asString())
    }

    @Test
    fun `stopped workers fail liveness, readiness and the existing health probe`() =
        testApplication {
            server()
            assertEquals(HttpStatusCode.OK, client.get("/internal/health/ready").status)
            worker.cancel()
            for (path in
                listOf("/internal/health/alive", "/internal/health/ready", "/internal/health")) {
                assertEquals(HttpStatusCode.ServiceUnavailable, client.get(path).status)
            }
        }

    @Test
    fun `incomplete Entra configuration stops startup before database migrations`() {
        val failure =
            assertFailsWith<IllegalArgumentException> {
                testApplication {
                    environment {
                        config = testApplicationConfig { put("AZURE_OPENID_CONFIG_JWKS_URI", " ") }
                    }
                    application.dependencies {
                        provide<Database> { error("Database opened before authentication") }
                    }
                    startApplication()
                }
            }
        assertTrue(failure.message.orEmpty().contains("Entra"))
    }

    @Test
    fun `API requires an unexpired JWT for this issuer and audience with a user identity`() =
        testApplication {
            server()
            assertEquals(HttpStatusCode.Unauthorized, client.post("/api/graphql").status)
            val documents = listOf("42/1", "nasjonal/42/1", "journalpost/42/1")
            for (path in documents) {
                assertEquals(HttpStatusCode.Unauthorized, client.get("/api/document/$path").status)
            }
            for (invalid in
                listOf(
                    token(audience = "other"),
                    token(issuer = "other"),
                    token(expires = Instant.now().minusSeconds(60)),
                    token(expires = null),
                    token(ident = " "),
                    token(username = " "),
                )) {
                val response = client.post("/api/graphql") { bearerAuth(invalid) }
                assertEquals(HttpStatusCode.Unauthorized, response.status)
            }
            assertEquals(HttpStatusCode.OK, client.get("/internal/health").status)
        }

    @Test
    fun `GraphQL isolates verified identity, call ID and patient header across concurrent operations`() =
        testApplication {
            server()
            val trace = "00-11111111111111111111111111111111-2222222222222222-01"
            coEvery { fetcher.getPasientNavn(any()) } coAnswers
                {
                    yield()
                    val user = currentUser()
                    assertTrue(user.groups.isEmpty())
                    val expectedId = if (user.navIdent == "first") trace else "request-second"
                    assertEquals(
                        expectedId,
                        currentCoroutineContext()[KtorCallIdContextElement]?.callId,
                    )
                    assertEquals(expectedId, MDC.get("x_request_id"))
                    Navn(
                        fornavn = user.navIdent,
                        mellomnavn = user.username,
                        etternavn = firstArg(),
                    )
                }
            coroutineScope {
                listOf("first", "second")
                    .map { id ->
                        async {
                            val result =
                                client.post("/api/graphql") {
                                    bearerAuth(token(id))
                                    header(
                                        "Traceparent",
                                        if (id == "first") trace else "x".repeat(129),
                                    )
                                    header(HttpHeaders.XRequestId, "request-$id")
                                    header("X-Pasient-Fnr", "patient-$id")
                                    contentType(ContentType.Application.Json)
                                    setBody(
                                        """{"query":"query A { __typename } query B { pasientNavn { fornavn mellomnavn etternavn } }","operationName":"B"}"""
                                    )
                                }
                            assertEquals(HttpStatusCode.OK, result.status)
                            val name =
                                jsonMapper.readTree(result.bodyAsText()).at("/data/pasientNavn")
                            assertEquals(id, name.path("fornavn").asString())
                            assertEquals("$id@example.org", name.path("mellomnavn").asString())
                            assertEquals("patient-$id", name.path("etternavn").asString())
                        }
                    }
                    .awaitAll()
            }
        }

    @Test
    fun `document endpoints check access and only serve matching documents`() = testApplication {
        server()
        val bytes = byteArrayOf(0, 5, -1, 42)
        val oppgave =
            createDigitalseringsoppgaveDbModel(
                oppgaveId = "42",
                dokumentInfoId = "123",
                journalpostId = "456",
            )
        coEvery { security.hasAccessToOppgave("42") } returns true
        coEvery { security.hasAccessToJournalpostId("456") } returns false
        coEvery { security.hasAccessToNasjonalOppgave("42", any()) } returns true
        coEvery { sykDig.getOppgave("42") } returns oppgave
        coEvery { saf.getPdfFraSaf("456", "123", oppgave.sykmeldingId.toString()) } returns
            PdfLoadingState.Good(bytes)
        coEvery { nasjonal.getRegisterPdf("42", "123") } returns
            PdfLoadingState.Error.EMPTY_RESPONSE
        val jwt = token()
        val pdf = client.get("/api/document/42/primary") { bearerAuth(jwt) }
        assertEquals(ContentType.Application.Pdf, pdf.contentType())
        assertEquals("SAMEORIGIN", pdf.headers["X-Frame-Options"])
        assertContentEquals(bytes, pdf.bodyAsBytes())
        val wrong = client.get("/api/document/42/999") { bearerAuth(jwt) }
        assertEquals(HttpStatusCode.BadRequest, wrong.status)
        val denied = client.get("/api/document/journalpost/456/123") { bearerAuth(jwt) }
        assertEquals(HttpStatusCode.Forbidden, denied.status)
        coVerify(exactly = 1) { saf.getPdfFraSaf(any(), any(), any()) }
        val empty = client.get("/api/document/nasjonal/42/123") { bearerAuth(jwt) }
        assertEquals(HttpStatusCode.OK, empty.status)
        assertEquals(ContentType.Text.Html, empty.contentType()?.withoutParameters())
        assertTrue(empty.bodyAsText().contains("Tomt svar frå SAF"))
    }

    companion object {
        private val keys =
            KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        private val jwk =
            mockk<Jwk> {
                io.mockk.every { algorithm } returns "RS256"
                io.mockk.every { publicKey } returns keys.public
            }
        private val jwks = JwkProvider { jwk }

        private fun token(
            ident: String = "user",
            username: String = "$ident@example.org",
            issuer: String = "issuer",
            audience: String = "syk-dig-backend",
            expires: Instant? = Instant.now().plusSeconds(120),
        ) =
            JWT.create()
                .withKeyId("test")
                .withIssuer(issuer)
                .withAudience(audience)
                .withClaim("NAVident", ident)
                .withClaim("preferred_username", username)
                .apply { expires?.let { withExpiresAt(it) } }
                .sign(Algorithm.RSA256(keys.public as RSAPublicKey, keys.private as RSAPrivateKey))
    }
}
