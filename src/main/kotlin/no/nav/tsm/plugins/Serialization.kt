package no.nav.tsm.plugins

import io.ktor.serialization.jackson3.jackson
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.defaultheaders.DefaultHeaders

fun Application.configureSerialization() {
    install(ContentNegotiation) { jackson {} }
    install(DefaultHeaders) {
        header("X-Frame-Options", "SAMEORIGIN")
        header("X-Content-Type-Options", "nosniff")
        header("Cache-Control", "no-store")
    }
}
