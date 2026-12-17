package no.nav.tsm.modules.nasjonal

import io.ktor.server.application.Application
import no.nav.tsm.modules.nasjonal.helsenett.configureHelsenettModule

fun Application.configureNasjonalModule() {
    configureHelsenettModule()
    configureNasjonalDependencies()
}
