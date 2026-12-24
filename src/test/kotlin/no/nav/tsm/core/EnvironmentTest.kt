package no.nav.tsm.core

import com.typesafe.config.ConfigException
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import no.nav.tsm.ktor.auth.texas.TexasTarget
import no.nav.tsm.ktor.nais.RuntimeCluster
import no.nav.tsm.utils.testApplicationConfig
import org.junit.jupiter.api.Test

class EnvironmentTest {
    @Test
    fun `application config binds NAIS settings and defaults Kafka to SSL`() {
        val config = testApplicationConfig()
        val env = initializeEnvironment(config)

        assertEquals("syk-dig-backend", env.runtime.name)
        assertEquals("SSL", config.property("kafka.securityProtocol").getString())
        assertEquals("oppgave", env.topics.oppgave)
        assertEquals("smreg", env.topics.smreg)
        assertEquals(
            "jdbc:postgresql://localhost:5432/syk-dig-backend?reWriteBatchedInserts=true&socketTimeout=30",
            env.postgres.jdbc,
        )
        assertEquals("syk-dig-backend", env.entra.audience)
        assertEquals("issuer", env.entra.issuer)
        assertEquals("https://issuer.invalid/keys", env.entra.jwksUri)
        assertEquals("korrigering", env.groups.korrigering)
        assertEquals("nasjonal", env.groups.nasjonal)
        assertEquals("utland", env.groups.utland)
        assertEquals("http://texas/token", env.texas.tokenEndpoint)
        assertEquals("http://texas/introspect", env.texas.introspectionEndpoint)
        assertEquals("http://texas/exchange", env.tokenExchangeEndpoint)
    }

    @Test
    fun `runtime uses the configured cluster and keeps the pod separate from the app`() {
        val config = testApplicationConfig {
            put("NAIS_POD_NAME", "syk-dig-backend-abc")
            put("NAIS_CLUSTER_NAME", "prod-gcp")
        }
        val runtime = initializeEnvironment(config).runtime

        assertEquals(RuntimeCluster.PROD, runtime.env)
        assertEquals("syk-dig-backend-abc", runtime.name)
        assertEquals("syk-dig-backend", runtime.appName)
        assertEquals("teamsykmelding", runtime.namespace)
    }

    @Test
    fun `downstream targets use their own cluster and normalize trailing slashes`() {
        val config = testApplicationConfig {
            put("SAF_URL", "https://saf.example.org/api/")
            put("SAF_CLIENT_ID", "dev-fss.team.saf")
        }
        val env = initializeEnvironment(config)

        assertEquals(RuntimeCluster.DEV, env.runtime.env)
        assertEquals("https://saf.example.org/api", env.external.saf.url)
        assertEquals(TexasTarget.DEV_FSS, env.external.saf.cluster)
        assertEquals("api://dev-fss.team.saf/.default", env.external.saf.scope)
        assertEquals(
            "api://dev-gcp.tilgangsmaskin.populasjonstilgangskontroll/.default",
            env.external.tilgangsmaskin.scope,
        )
    }

    @Test
    fun `missing and blank required settings fail at startup`() {
        assertFailsWith<ConfigException.UnresolvedSubstitution> {
            testApplicationConfig { remove("NAIS_TOKEN_EXCHANGE_ENDPOINT") }
        }
        val failure =
            assertFailsWith<IllegalArgumentException> {
                initializeEnvironment(
                    testApplicationConfig { put("SYKMELDING_NASJONAL_GROUP_ID", " ") }
                )
            }
        assertContains(failure.message.orEmpty(), "auth.groups.nasjonal")
    }

    @Test
    fun `malformed or unknown Texas targets are rejected`() {
        for (target in listOf("dev-gcp.saf", "dev-gcp..saf", "unknown.team.saf")) {
            val failure =
                assertFailsWith<IllegalArgumentException> {
                    initializeEnvironment(testApplicationConfig { put("SAF_CLIENT_ID", target) })
                }
            assertContains(failure.message.orEmpty(), "external.saf.target")
        }
    }
}
