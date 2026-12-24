package no.nav.tsm.core.kafka

import io.ktor.server.plugins.di.dependencies
import io.ktor.server.testing.testApplication
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertEquals
import no.nav.tsm.core.Environment
import no.nav.tsm.core.common.ReceivedSykmelding
import no.nav.tsm.core.initializeEnvironment
import no.nav.tsm.plugins.configureDependencies
import no.nav.tsm.utils.testApplicationConfig
import org.apache.kafka.clients.producer.MockProducer
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.common.serialization.StringSerializer
import org.junit.jupiter.api.Test

class SykmeldingProducerTest {
    @Test
    fun `source headers identify the application rather than its pod`() = testApplication {
        val config = testApplicationConfig { put("NAIS_POD_NAME", "syk-dig-backend-abc") }
        val kafka =
            MockProducer<String, ReceivedSykmelding>(true, null, StringSerializer()) { _, _ ->
                byteArrayOf()
            }
        application {
            dependencies {
                provide<Environment> { initializeEnvironment(config) }
                provide<Producer<String, ReceivedSykmelding>> { kafka }
            }
            configureDependencies()
        }
        startApplication()
        val producer: SykmeldingProducer by application.dependencies
        producer.send(mockk { every { sykmelding.id } returns "id" })

        val record = kafka.history().single()
        assertEquals(OK_SYKMELDING_TOPIC, record.topic())
        assertEquals("id", record.key())
        assertEquals(
            "syk-dig-backend",
            record.headers().lastHeader("source-app").value().decodeToString(),
        )
        assertEquals(
            "teamsykmelding",
            record.headers().lastHeader("source-namespace").value().decodeToString(),
        )
    }
}
