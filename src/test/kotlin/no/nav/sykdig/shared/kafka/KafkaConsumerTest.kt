package no.nav.sykdig.shared.kafka

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.fail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import no.nav.tsm.ktor.kafka.consumer.onRecord
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.consumer.MockConsumer
import org.apache.kafka.common.TopicPartition
import org.junit.jupiter.api.Test

class KafkaConsumerTest {
    private val partition = TopicPartition("oppgave", 0)
    private val partitions = setOf(partition)

    private fun consumer(record: ConsumerRecord<String, ByteArray?>) =
        MockConsumer<String, ByteArray?>("earliest").apply {
            schedulePollTask {
                rebalance(partitions)
                updateBeginningOffsets(mapOf(partition to 0L))
                addRecord(record)
            }
        }

    @Test
    fun `failed handling rewinds to the same record and commits only after success`() =
        runBlocking {
            val record =
                ConsumerRecord<String, ByteArray?>(
                    "oppgave",
                    0,
                    0,
                    "key",
                    "\"value\"".toByteArray(),
                )
            val consumer = consumer(record)
            consumer.schedulePollTask {
                assertEquals(0L, consumer.position(partition))
                assertEquals(null, consumer.committed(partitions)[partition])
                consumer.addRecord(record)
            }
            consumer.schedulePollTask { throw CancellationException("Done") }
            var attempts = 0
            val topic =
                onRecord<String>(
                    name = partition.topic(),
                    onRecord = { value, meta ->
                        assertEquals("key", meta.key)
                        assertEquals("value", value)
                        if (++attempts == 1) error("Temporary failure")
                    },
                    onTombstone = { fail("Unexpected tombstone") },
                )
            consumer.use {
                assertFailsWith<CancellationException> { consume(consumer, topic) }
                assertEquals(2, attempts)
                assertEquals(1L, consumer.committed(partitions)[partition]?.offset())
            }
        }

    @Test
    fun `tombstone is committed after handling the original key`() = runBlocking {
        consumer(ConsumerRecord("oppgave", 0, 0, "deleted", null)).use { consumer ->
            consumer.schedulePollTask { throw CancellationException("Done") }
            var deleted: String? = null
            val topic =
                onRecord<String>(
                    name = partition.topic(),
                    onRecord = { _ -> fail("Expected a tombstone") },
                    onTombstone = { meta ->
                        assertEquals(null, consumer.committed(partitions)[partition])
                        deleted = meta.key
                    },
                )
            assertFailsWith<CancellationException> { consume(consumer, topic) }
            assertEquals("deleted", deleted)
            assertEquals(1L, consumer.committed(partitions)[partition]?.offset())
        }
    }

    @Test
    fun `JSON null is not a Kafka tombstone and cannot trigger deletion`() = runBlocking {
        consumer(ConsumerRecord("oppgave", 0, 0, "key", " null ".toByteArray())).use { consumer ->
            consumer.schedulePollTask { throw CancellationException("Done") }
            val topic =
                onRecord<String>(
                    name = partition.topic(),
                    onRecord = { _ -> fail("Expected invalid payload") },
                    onTombstone = { fail("Only a null Kafka value is a tombstone") },
                )
            assertFailsWith<CancellationException> { consume(consumer, topic) }
            assertEquals(0L, consumer.position(partition))
            assertEquals(null, consumer.committed(partitions)[partition])
        }
    }

    @Test
    fun `unkeyed events reach handlers that only need the value`() = runBlocking {
        consumer(ConsumerRecord("oppgave", 0, 0, null, "42".toByteArray())).use { consumer ->
            consumer.schedulePollTask { throw CancellationException("Done") }
            var received: Int? = null
            val topic =
                onRecord<Int>(
                    name = partition.topic(),
                    onRecord = { value -> received = value },
                    onTombstone = { fail("Unexpected tombstone") },
                )
            assertFailsWith<CancellationException> { consume(consumer, topic) }
            assertEquals(42, received)
            assertEquals(1L, consumer.committed(partitions)[partition]?.offset())
        }
    }

    @Test
    fun `a tombstone without a key is not handled or committed`() = runBlocking {
        consumer(ConsumerRecord("oppgave", 0, 0, null, null)).use { consumer ->
            consumer.schedulePollTask { throw CancellationException("Done") }
            val topic =
                onRecord<String>(
                    name = partition.topic(),
                    onRecord = { _ -> fail("Expected a tombstone") },
                    onTombstone = { fail("Cannot delete without a key") },
                )
            assertFailsWith<CancellationException> { consume(consumer, topic) }
            assertEquals(0L, consumer.position(partition))
            assertEquals(null, consumer.committed(partitions)[partition])
        }
    }

    @Test
    fun `handler cancellation is not retried or committed`() = runBlocking {
        consumer(ConsumerRecord("oppgave", 0, 0, "key", "42".toByteArray())).use { consumer ->
            consumer.schedulePollTask { fail("Consumer polled after cancellation") }
            val topic =
                onRecord<Int>(
                    name = partition.topic(),
                    onRecord = { _ -> throw CancellationException("Stopping") },
                    onTombstone = { fail("Unexpected tombstone") },
                )
            assertFailsWith<CancellationException> { consume(consumer, topic) }
            assertEquals(null, consumer.committed(partitions)[partition])
        }
    }
}
