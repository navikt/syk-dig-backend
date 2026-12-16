package no.nav.sykdig.shared.config

import com.auth0.jwk.JwkProvider
import io.ktor.http.auth.HttpAuthHeader
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.parseAuthorizationHeader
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

fun Application.setupAuth(jwkProvider: JwkProvider, issuer: String, audience: String) {
    install(Authentication) {
        jwt("jwt") {
            verifier(jwkProvider, issuer) {
                withAudience(audience)
                withClaimPresence("exp")
            }
            validate { credentials ->
                val token =
                    (request.parseAuthorizationHeader() as? HttpAuthHeader.Single)?.blob
                        ?: return@validate null
                val username = credentials.payload.getClaim("preferred_username").asString()
                val navIdent = credentials.payload.getClaim("NAVident").asString()
                if (username.isNullOrBlank() || navIdent.isNullOrBlank()) return@validate null
                val groups = credentials.payload.getClaim("groups").asList(String::class.java)
                RequestUser(username, navIdent, groups.orEmpty().toSet(), token)
            }
        }
    }
}

suspend fun <T> ApplicationCall.withUser(block: suspend () -> T): T =
    withContext(Dispatchers.IO + requireNotNull(principal<RequestUser>())) { block() }

suspend fun currentUser(): RequestUser =
    checkNotNull(coroutineContext[RequestUser]) { "Missing authenticated user" }
