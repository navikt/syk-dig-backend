package no.nav.sykdig.shared.kafka

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.consumer.MockConsumer
import org.apache.kafka.common.TopicPartition
import org.junit.jupiter.api.Test

class KafkaConsumerTest {
    @Test
    fun `failed handling rewinds to the same record and commits only after success`() =
        runBlocking {
            val consumer = MockConsumer<String, String>("earliest")
            val partition = TopicPartition("oppgave", 0)
            val record = ConsumerRecord("oppgave", 0, 0, "key", "value")
            val partitions = setOf(partition)
            consumer.schedulePollTask {
                consumer.rebalance(partitions)
                consumer.updateBeginningOffsets(mapOf(partition to 0L))
                consumer.addRecord(record)
            }
            consumer.schedulePollTask {
                assertEquals(0L, consumer.position(partition))
                assertEquals(null, consumer.committed(partitions)[partition])
                consumer.addRecord(record)
            }
            consumer.schedulePollTask { throw CancellationException("Done") }
            var attempts = 0
            consumer.use {
                assertFailsWith<CancellationException> {
                    consume(consumer, partition.topic()) {
                        if (++attempts == 1) error("Temporary failure")
                    }
                }
                assertEquals(2, attempts)
                assertEquals(1L, consumer.committed(partitions)[partition]?.offset())
            }
        }
}
