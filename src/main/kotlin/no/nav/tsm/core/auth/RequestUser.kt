package no.nav.tsm.core.auth

import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.principal
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class RequestUser(
    val username: String,
    val navIdent: String,
    val groups: Set<String>,
    val token: String,
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<RequestUser>
}

suspend fun <T> ApplicationCall.withUser(block: suspend () -> T): T =
    withContext(Dispatchers.IO + requireNotNull(principal<RequestUser>())) { block() }

suspend fun currentUser(): RequestUser =
    checkNotNull(coroutineContext[RequestUser]) { "Missing authenticated user" }
