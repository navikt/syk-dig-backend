package no.nav.tsm.modules.tilgangskontroll

import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.plugins.di.resolve
import no.nav.tsm.core.Environment
import no.nav.tsm.core.http.DownstreamClientFactory

fun Application.configureTilgangskontrollModule() {
    val env: Environment by dependencies
    val clients: DownstreamClientFactory by dependencies
    dependencies {
        provide<TilgangskontrollOboClient> {
            TilgangskontrollOboClient(clients.obo(env.external.tilgangsmaskin))
        }
        provide<OppgaveSecurityService> {
            OppgaveSecurityService(
                tilgangskontrollOboClient = resolve(),
                sykDigOppgaveService = resolve(),
                safGraphQlClient = resolve(),
                personService = resolve(),
                nasjonalDbService = resolve(),
                sykmeldingKorrigeringGroupId = env.groups.korrigering,
                sykmeldingNasjonalGroupId = env.groups.nasjonal,
                sykmeldingUtlandGroupId = env.groups.utland,
                utenlandskOppgaveService = resolve(),
            )
        }
    }
}
