package no.nav.tsm.core.utils

import no.nav.tsm.ktor.logger
import no.nav.tsm.ktor.teamLogger
import org.slf4j.Logger
import org.slf4j.LoggerFactory

inline fun <reified T> T.applog(): Logger = logger()

fun applog(clazz: String): Logger {
    return LoggerFactory.getLogger(clazz)
}

inline fun <reified T> T.securelog(): Logger = teamLogger()

inline fun <reified T> T.auditlog(): Logger {
    return LoggerFactory.getLogger("auditLogger")
}

data class LoggingMeta(
    val mottakId: String,
    val journalpostId: String?,
    val dokumentInfoId: String?,
    val msgId: String,
    val sykmeldingId: String,
)
