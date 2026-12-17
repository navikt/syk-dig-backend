package no.nav.tsm

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.testing.testApplication
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import no.nav.tsm.core.Environment
import no.nav.tsm.core.kafka.SYK_DIG_OPPGAVE_TOPIC
import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.ktor.auth.entra.EntraAuthConfig
import no.nav.tsm.ktor.kafka.test.send
import no.nav.tsm.modules.nasjonal.util.testDataPapirManuellOppgave
import no.nav.tsm.modules.utenlandsk.kafka.DigitaliseringsoppgaveScanning
import org.apache.kafka.clients.admin.Admin
import org.apache.kafka.clients.admin.NewTopic
import org.apache.kafka.clients.consumer.OffsetAndMetadata
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.TopicPartition
import org.apache.kafka.common.serialization.ByteArraySerializer
import org.apache.kafka.common.serialization.StringSerializer
import org.junit.jupiter.api.Test
import org.testcontainers.kafka.ConfluentKafkaContainer

class SykDigBackendApplicationTests : IntegrationTest() {
    @Test
    fun `database migrations run on startup`() {
        assertNotNull(db.flyway.info().current())
        assertTrue(db.flyway.info().pending().isEmpty())
    }

    @Test
    fun `application starts consumers and exposes NAIS endpoints`() {
        ConfluentKafkaContainer("confluentinc/cp-kafka:8.1.0").use { kafka ->
            kafka.start()
            val env = testEnvironment(kafka.bootstrapServers)
            val groups =
                mapOf(
                    "smregistrering-backend-consumer" to env.smregTopic,
                    "syk-dig-oppgavelytter-consumer" to env.oppgaveTopic,
                    "syk-dig-backend-consumer" to SYK_DIG_OPPGAVE_TOPIC,
                )
            val kafkaConfig = mapOf("bootstrap.servers" to kafka.bootstrapServers)
            Admin.create(kafkaConfig).use { admin ->
                admin.createTopics(groups.values.map { NewTopic(it, 1, 1) }).all().get()
                groups.forEach { (group, topic) ->
                    admin
                        .alterConsumerGroupOffsets(
                            group,
                            mapOf(TopicPartition(topic, 0) to OffsetAndMetadata(0)),
                        )
                        .all()
                        .get()
                }
                val id = UUID.randomUUID().toString()
                val record =
                    DigitaliseringsoppgaveScanning("42", "fnr", "12", "34", emptyList(), "UTLAND")
                env.kafka.producer<DigitaliseringsoppgaveScanning>().use {
                    it.send(ProducerRecord(SYK_DIG_OPPGAVE_TOPIC, id, record)).get()
                }
                testApplication {
                    environment { config = ApplicationConfig("application.conf") }
                    application.dependencies {
                        provide<Environment> { env }
                        provide<EntraAuthConfig> { testEntraConfig() }
                    }
                    val task = nasjonalDbService.saveOppgave(testDataPapirManuellOppgave(123))
                    KafkaProducer(kafkaConfig, StringSerializer(), ByteArraySerializer()).use {
                        it.send(env.smregTopic, task.sykmeldingId, null)
                    }
                    startApplication()
                    withTimeout(30_000) {
                        while (oppgaveRepository.getOppgave("42") == null) delay(100)
                        while (
                            nasjonalOppgaveRepository.findBySykmeldingId(task.sykmeldingId) != null
                        ) {
                            delay(100)
                        }
                    }
                    assertEquals(id, oppgaveRepository.getOppgave("42")?.sykmeldingId.toString())
                    val health = client.get("/internal/health")
                    assertEquals(HttpStatusCode.OK, health.status)
                    assertEquals(
                        "UP",
                        jsonMapper.readTree(health.bodyAsText()).path("status").asString(),
                    )
                    val metrics = client.get("/internal/prometheus").bodyAsText()
                    assertTrue(metrics.contains("sykdigbackend_mottatt_oppgave_counter_total 1.0"))
                    val schema = jsonMapper.readTree(client.get("/schema.json").bodyAsText())
                    assertEquals("Query", schema.at("/data/__schema/queryType/name").asString())
                }
                groups.forEach { (group, topic) ->
                    val offsets =
                        admin.listConsumerGroupOffsets(group).partitionsToOffsetAndMetadata().get()
                    val expected = if (topic == env.oppgaveTopic) 0L else 1L
                    assertEquals(
                        expected,
                        offsets.getValue(TopicPartition(topic, 0)).offset(),
                        group,
                    )
                }
            }
        }
    }

    private fun testEnvironment(brokers: String) =
        Environment(
            buildMap {
                put("NAIS_APP_NAME", "syk-dig-backend")
                put("NAIS_NAMESPACE", "teamsykmelding")
                put("NAIS_CLUSTER_NAME", "dev-gcp")
                put("ELECTOR_PATH", "dont_look_for_leader")
                put("DB_HOST", postgres.host)
                put("DB_PORT", postgres.firstMappedPort.toString())
                put("DB_DATABASE", postgres.databaseName)
                put("DB_USERNAME", postgres.username)
                put("DB_PASSWORD", postgres.password)
                put("NAIS_TOKEN_ENDPOINT", "http://texas/token")
                put("NAIS_TOKEN_INTROSPECTION_ENDPOINT", "http://texas/introspect")
                put("NAIS_TOKEN_EXCHANGE_ENDPOINT", "http://texas/exchange")
                put("SYKMELDING_KORIGERING_GROUP_ID", "korrigering")
                put("SYKMELDING_NASJONAL_GROUP_ID", "nasjonal")
                put("SYKMELDING_UTLAND_GROUP_ID", "utland")
                put("KAFKA_BROKERS", brokers)
                put("KAFKA_SECURITY_PROTOCOL", "PLAINTEXT")
                put("KAFKA_TRUSTSTORE_PATH", "")
                put("KAFKA_KEYSTORE_PATH", "")
                put("KAFKA_CREDSTORE_PASSWORD", "")
                put("OPPGAVE_TOPIC", "oppgave")
                put("SMREG_TOPIC", "smreg")
                put("TILGANGSMASKIN_SCOPE", "dev-gcp.tilgangsmaskin.populasjonstilgangskontroll")
                put("TILGANGSMASKIN_URL", "http://tilgangsmaskin")
                listOf(
                        "SAF",
                        "PDL",
                        "KODEVERK",
                        "DOKARKIV",
                        "OPPGAVE",
                        "HELSENETT",
                        "SMTSS",
                        "SYFOSMREGLER",
                    )
                    .forEach {
                        put("${it}_URL", "http://${it.lowercase()}")
                        put("${it}_CLIENT_ID", "dev-gcp.test.${it.lowercase()}")
                    }
            }
        )
}
