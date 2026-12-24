package no.nav.tsm.core.kafka

import org.apache.kafka.clients.CommonClientConfigs
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.common.config.SslConfigs
import org.apache.kafka.common.serialization.ByteArrayDeserializer
import org.apache.kafka.common.serialization.StringDeserializer
import org.apache.kafka.common.serialization.StringSerializer

const val SYK_DIG_OPPGAVE_TOPIC = "teamsykmelding.syk-dig-oppgave"
const val OK_SYKMELDING_TOPIC = "teamsykmelding.ok-sykmelding"
const val OPPRETT_SYKMELDING_TOPIC = "teamsykmelding.opprett-sykmelding"

class AivenKafkaConfig(
    private val clientId: String,
    kafkaBrokers: String,
    kafkaSecurityProtocol: String,
    kafkaTruststorePath: String,
    kafkaCredstorePassword: String,
    kafkaKeystorePath: String,
) {
    private val common =
        mapOf(
            CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG to kafkaBrokers,
            CommonClientConfigs.SECURITY_PROTOCOL_CONFIG to kafkaSecurityProtocol,
            SslConfigs.SSL_ENDPOINT_IDENTIFICATION_ALGORITHM_CONFIG to "",
            SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG to "JKS",
            SslConfigs.SSL_KEYSTORE_TYPE_CONFIG to "PKCS12",
            SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG to kafkaTruststorePath,
            SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG to kafkaCredstorePassword,
            SslConfigs.SSL_KEYSTORE_LOCATION_CONFIG to kafkaKeystorePath,
            SslConfigs.SSL_KEYSTORE_PASSWORD_CONFIG to kafkaCredstorePassword,
            SslConfigs.SSL_KEY_PASSWORD_CONFIG to kafkaCredstorePassword,
        )

    fun <T> producer(topic: String) =
        KafkaProducer<String, T>(
            common +
                mapOf(
                    ProducerConfig.CLIENT_ID_CONFIG to "$clientId-$topic",
                    ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG to StringSerializer::class.java,
                    ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG to
                        JacksonKafkaSerializer::class.java,
                    ProducerConfig.ACKS_CONFIG to "all",
                    ProducerConfig.RETRIES_CONFIG to 10,
                    ProducerConfig.RETRY_BACKOFF_MS_CONFIG to 100,
                )
        )

    fun consumer(groupId: String, autoOffsetReset: String) =
        KafkaConsumer<String, ByteArray?>(
            common +
                mapOf(
                    ConsumerConfig.CLIENT_ID_CONFIG to "$clientId-$groupId",
                    ConsumerConfig.GROUP_ID_CONFIG to groupId,
                    ConsumerConfig.AUTO_OFFSET_RESET_CONFIG to autoOffsetReset,
                    ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG to false,
                    ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG to StringDeserializer::class.java,
                    ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG to
                        ByteArrayDeserializer::class.java,
                    ConsumerConfig.MAX_POLL_RECORDS_CONFIG to 1,
                    ConsumerConfig.MAX_POLL_INTERVAL_MS_CONFIG to 15 * 60_000,
                    ConsumerConfig.CONNECTIONS_MAX_IDLE_MS_CONFIG to 16 * 60_000L,
                )
        )
}
