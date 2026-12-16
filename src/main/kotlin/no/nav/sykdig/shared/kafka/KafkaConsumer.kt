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
import no.nav.sykdig.shared.applog
import no.nav.sykdig.shared.config.kafka.AivenKafkaConfig
import org.apache.kafka.clients.consumer.Consumer
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.common.TopicPartition

private val log = applog("no.nav.sykdig.kafka")

fun CoroutineScope.startConsumer(
    config: AivenKafkaConfig,
    topic: String,
    groupId: String,
    autoOffsetReset: String,
    handle: suspend (ConsumerRecord<String, String>) -> Unit,
) =
    launch(Dispatchers.IO) {
        try {
            config.consumer(groupId, autoOffsetReset).use { consume(it, topic, handle) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.error("Kafka consumer for $topic stopped; marking application unhealthy", e)
        }
    }

internal suspend fun consume(
    consumer: Consumer<String, String>,
    topic: String,
    handle: suspend (ConsumerRecord<String, String>) -> Unit,
) {
    consumer.subscribe(listOf(topic))
    var retryDelay = 1_000L
    while (coroutineContext.isActive) {
        // max.poll.records is one, so a failed record cannot be skipped by a later commit.
        val records = consumer.poll(Duration.ofSeconds(1))
        if (records.isEmpty) continue
        val record = records.single()
        coroutineContext.ensureActive()
        try {
            handle(record)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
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
