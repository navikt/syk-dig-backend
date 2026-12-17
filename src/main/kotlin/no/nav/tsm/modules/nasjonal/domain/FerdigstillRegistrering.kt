package no.nav.tsm.modules.nasjonal.domain

import no.nav.tsm.modules.gosys.domain.NasjonalOppgaveResponse

data class FerdigstillRegistrering(
    val oppgaveId: Int?,
    val journalpostId: String,
    val dokumentInfoId: String?,
    val pasientFnr: String,
    val sykmeldingId: String,
    val sykmelder: Sykmelder,
    val navEnhet: String,
    val veileder: Veileder,
    val avvist: Boolean,
    val oppgave: NasjonalOppgaveResponse?,
)

class Veileder(val veilederIdent: String)
