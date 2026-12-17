package no.nav.tsm

import io.ktor.server.application.Application
import no.nav.tsm.modules.dokarkiv.configureDokarkivModule
import no.nav.tsm.modules.gosys.configureGosysModule
import no.nav.tsm.modules.graphql.configureGraphQLModule
import no.nav.tsm.modules.jobs.configureJobsModule
import no.nav.tsm.modules.nasjonal.configureNasjonalModule
import no.nav.tsm.modules.pdl.configurePdlModule
import no.nav.tsm.modules.saf.configureSafModule
import no.nav.tsm.modules.tilgangskontroll.configureTilgangskontrollModule
import no.nav.tsm.modules.utenlandsk.configureUtenlandskModule
import no.nav.tsm.plugins.*

fun Application.module() {
    configureDependencies()
    configureAuthentication()
    val db = configureDatabase()
    configureMonitoring()
    configureSerialization()
    configureStatusPages()

    configurePdlModule()
    configureSafModule()
    configureGosysModule()
    configureNasjonalModule()
    configureUtenlandskModule()
    configureTilgangskontrollModule()
    configureDokarkivModule()
    configureGraphQLModule()

    val jobs = configureJobsModule()
    configureInternalRoutes { jobs.all { it.isActive } && db.isHealthy() }
}
