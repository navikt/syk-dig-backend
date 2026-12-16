package no.nav.sykdig.shared.config

import com.github.benmanes.caffeine.cache.Caffeine
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.basicAuth
import io.ktor.client.request.forms.submitForm
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import java.time.Duration
import java.time.Instant

class AzureAdClient(
    private val client: HttpClient,
    private val endpoint: String,
    private val clientId: String,
    private val clientSecret: String,
) {
    private class TokenResponse(val access_token: String, val expires_in: Long)

    private class CachedToken(val token: String, val expiresAt: Instant)

    private val tokens =
        Caffeine.newBuilder()
            .maximumSize(1000)
            .expireAfterWrite(Duration.ofHours(1))
            .build<Pair<String, String?>, CachedToken>()

    suspend fun clientCredentials(scope: String) = token(scope, null)

    suspend fun onBehalfOf(scope: String) = token(scope, currentUser().token)

    private suspend fun token(scope: String, assertion: String?): String {
        val key = scope to assertion
        val cached = tokens.getIfPresent(key)
        if (cached != null && cached.expiresAt.isAfter(Instant.now())) return cached.token

        val form = parameters {
            append("scope", scope)
            if (assertion == null) {
                append("grant_type", "client_credentials")
            } else {
                append("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer")
                append("assertion", assertion)
                append("requested_token_use", "on_behalf_of")
            }
        }
        val response = client.submitForm(endpoint, form) { basicAuth(clientId, clientSecret) }
        check(response.status.isSuccess()) { "Azure token request failed: ${response.status}" }
        val result = response.body<TokenResponse>()
        check(result.access_token.isNotBlank() && result.expires_in > 0) {
            "Invalid Azure token response"
        }
        tokens.put(
            key,
            CachedToken(result.access_token, Instant.now().plusSeconds(result.expires_in - 60)),
        )
        return result.access_token
    }
}
