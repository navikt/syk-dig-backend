package no.nav.sykdig.shared.config

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import no.nav.sykdig.ServiceEndpoint
import no.nav.tsm.ktor.auth.texas.Texas

class EntraTokens(
    private val texas: Texas,
    private val http: HttpClient,
    private val exchangeEndpoint: String,
) {
    suspend fun application(endpoint: ServiceEndpoint): String =
        texas.entraIdToken(endpoint.namespace, endpoint.app, endpoint.cluster).token

    suspend fun onBehalfOf(endpoint: ServiceEndpoint): String {
        val userToken = currentUser().token
        val response =
            http.post(exchangeEndpoint) {
                contentType(ContentType.Application.Json)
                setBody(
                    mapOf(
                        "identity_provider" to "entra_id",
                        "target" to endpoint.scope,
                        "user_token" to userToken,
                    )
                )
            }
        check(response.status.isSuccess()) { "Texas token exchange failed: ${response.status}" }
        val result = response.body<TokenResponse>()
        check(result.access_token.isNotBlank() && result.expires_in > 0) {
            "Invalid Texas token response"
        }
        return result.access_token
    }

    private class TokenResponse(val access_token: String, val expires_in: Long)
}
