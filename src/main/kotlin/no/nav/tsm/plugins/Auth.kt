package no.nav.tsm.plugins

import com.auth0.jwk.JwkProvider
import com.auth0.jwk.JwkProviderBuilder
import io.ktor.http.auth.HttpAuthHeader
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.parseAuthorizationHeader
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.plugins.di.resolve
import java.net.URI
import java.time.Duration
import java.util.concurrent.TimeUnit
import no.nav.tsm.core.Environment
import no.nav.tsm.core.auth.RequestUser
import no.nav.tsm.ktor.auth.entra.EntraAuthConfig

internal const val JWT_AUTH = "jwt"

fun Application.configureAuthentication() {
    dependencies {
        provide<EntraAuthConfig> { resolve<Environment>().entra }
        provide<JwkProvider> {
            val entra = resolve<EntraAuthConfig>()
            JwkProviderBuilder(URI.create(entra.jwksUri).toURL())
                .cached(10, Duration.ofHours(24))
                .rateLimited(10, 1, TimeUnit.MINUTES)
                .build()
        }
    }
    val entra: EntraAuthConfig by dependencies
    val jwkProvider: JwkProvider by dependencies
    val issuer = entra.issuer
    val audience = entra.audience
    require(issuer.isNotBlank() && audience.isNotBlank() && entra.jwksUri.isNotBlank()) {
        "Entra issuer, audience and JWKS URI are required"
    }

    install(Authentication) {
        jwt(JWT_AUTH) {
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
