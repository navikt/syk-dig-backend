package no.nav.tsm.core.http

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.server.plugins.di.annotations.Named
import no.nav.tsm.core.Environment
import no.nav.tsm.core.ServiceEndpoint
import no.nav.tsm.core.auth.currentUser
import no.nav.tsm.ktor.auth.texas.Texas
import no.nav.tsm.ktor.auth.texas.TexasToken

internal class DownstreamClientFactory(
    @Named(RETRY_HTTP_CLIENT) private val http: HttpClient,
    private val texas: Texas,
    private val environment: Environment,
) {
    fun m2m(endpoint: ServiceEndpoint) =
        DownstreamClient(http, endpoint) { texas.entraIdToken(it.namespace, it.app, it.cluster) }

    fun obo(endpoint: ServiceEndpoint) = DownstreamClient(http, endpoint, ::onBehalfOf)

    private suspend fun onBehalfOf(endpoint: ServiceEndpoint): TexasToken {
        val userToken = currentUser().token
        val response =
            http.post(environment.tokenExchangeEndpoint) {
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
        return TexasToken(result.access_token)
    }

    private class TokenResponse(val access_token: String, val expires_in: Long)
}
