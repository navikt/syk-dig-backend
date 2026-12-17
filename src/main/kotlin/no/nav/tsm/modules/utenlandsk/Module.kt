package no.nav.tsm.modules.utenlandsk

import io.ktor.server.application.Application
import no.nav.tsm.modules.utenlandsk.poststed.configurePoststedModule

fun Application.configureUtenlandskModule() {
    configurePoststedModule()
    configureUtenlandskDependencies()
}
