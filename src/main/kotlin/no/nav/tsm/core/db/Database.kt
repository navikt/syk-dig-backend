package no.nav.tsm.core.db

import com.zaxxer.hikari.HikariDataSource
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no.nav.tsm.core.utils.applog
import no.nav.tsm.core.utils.jsonMapper
import org.flywaydb.core.Flyway
import org.postgresql.util.PGobject

class Database(url: String, username: String, password: String) : AutoCloseable {
    private val dataSource =
        HikariDataSource().apply {
            jdbcUrl = url
            this.username = username
            this.password = password
            minimumIdle = 1
            maximumPoolSize = 5
            keepaliveTime = 30_000
            idleTimeout = 0
            maxLifetime = 600_000
            connectionTimeout = 30_000
            validationTimeout = 5_000
        }

    val flyway = Flyway.configure().dataSource(dataSource).load()

    suspend fun isHealthy(): Boolean =
        try {
            connection { it.isValid(5) }
        } catch (e: SQLException) {
            applog().error("Database health check failed", e)
            false
        }

    // A service transaction can span suspending HTTP calls and nested repository writes.
    private class Transaction(val connection: Connection) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<Transaction>
    }

    suspend fun <T> transaction(block: suspend () -> T): T {
        if (coroutineContext[Transaction] != null) return block()
        return withContext(Dispatchers.IO) {
            dataSource.connection.use { connection ->
                connection.autoCommit = false
                try {
                    val result = withContext(Transaction(connection)) { block() }
                    connection.commit()
                    result
                } catch (failure: Throwable) {
                    connection.rollback()
                    throw failure
                }
            }
        }
    }

    private suspend fun <T> connection(block: (Connection) -> T): T {
        val transaction = coroutineContext[Transaction]
        return if (transaction != null) block(transaction.connection)
        else withContext(Dispatchers.IO) { dataSource.connection.use(block) }
    }

    private suspend fun <T> statement(
        sql: String,
        params: Array<out Any?>,
        block: (PreparedStatement) -> T,
    ): T = connection { connection ->
        connection.prepareStatement(sql).use { statement ->
            params.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
            block(statement)
        }
    }

    suspend fun update(sql: String, vararg params: Any?): Int =
        statement(sql, params) { it.executeUpdate() }

    suspend fun <T> query(sql: String, vararg params: Any?, map: (ResultSet) -> T): List<T> =
        statement(sql, params) { statement ->
            statement.executeQuery().use { rows ->
                buildList { while (rows.next()) add(map(rows)) }
            }
        }

    override fun close() = dataSource.close()
}

fun Any.toPGObject() =
    PGobject().also {
        it.type = "jsonb"
        it.value = jsonMapper.writeValueAsString(this)
    }
