package no.nav.sykdig.shared.kafka

import java.time.Duration
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import no.nav.sykdig.shared.config.kafka.AivenKafkaConfig
import no.nav.sykdig.shared.jsonMapper
import no.nav.tsm.ktor.kafka.consumer.KafkaTopic
import no.nav.tsm.ktor.kafka.consumer.RecordMeta
import no.nav.tsm.ktor.kafka.consumer.toRecordMeta
import no.nav.tsm.ktor.logger
import org.apache.kafka.clients.consumer.Consumer
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.common.TopicPartition
import tools.jackson.core.JsonToken

private val log = logger()

fun CoroutineScope.startConsumer(
    config: AivenKafkaConfig,
    groupId: String,
    autoOffsetReset: String,
    topic: KafkaTopic.Unbatched<*>,
) =
    launch(Dispatchers.IO) {
        try {
            config.consumer(groupId, autoOffsetReset).use { consume(it, topic) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.error("Kafka consumer for ${topic.topic} stopped; marking application unhealthy", e)
        }
    }

internal suspend fun consume(
    consumer: Consumer<String, ByteArray?>,
    handler: KafkaTopic.Unbatched<*>,
) {
    val topic = handler.topic
    consumer.subscribe(listOf(topic))
    var retryDelay = 1_000L
    while (coroutineContext.isActive) {
        // max.poll.records is one, so a failed record cannot be skipped by a later commit.
        val records = consumer.poll(Duration.ofSeconds(1))
        if (records.isEmpty) continue
        val record = records.single()
        coroutineContext.ensureActive()
        try {
            record.dispatchTo(handler)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            (e.cause as? CancellationException)?.let { throw it }
            log.error(
                "Failed to process $topic partition ${record.partition()} offset ${record.offset()}; retrying",
                e,
            )
            consumer.seek(TopicPartition(topic, record.partition()), record.offset())
            delay(retryDelay)
            retryDelay = (retryDelay * 3 / 2).coerceAtMost(600_000L)
            continue
        }
        consumer.commitSync()
        retryDelay = 1_000L
    }
}

private suspend fun ConsumerRecord<String, ByteArray?>.dispatchTo(
    handler: KafkaTopic.Unbatched<*>
) {
    val value = value()
    if (value != null) {
        require(jsonMapper.createParser(value).use { it.nextToken() != JsonToken.VALUE_NULL }) {
            "JSON null is not a Kafka tombstone"
        }
    }
    val meta =
        if (key() != null) {
            toRecordMeta()
        } else {
            require(value != null && handler is KafkaTopic.Record<*>) {
                "Missing key for ${topic()}"
            }
            RecordMeta("", topic(), partition(), offset(), timestamp(), headers())
        }
    handler.handleRecord(value, meta, jsonMapper)
}
