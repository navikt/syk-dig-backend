package no.nav.sykdig.nasjonal.db.models

import java.time.OffsetDateTime
import java.util.*
import no.nav.sykdig.nasjonal.models.PapirSmRegistering

data class NasjonalManuellOppgaveDAO(
    val id: UUID? = null,
    val sykmeldingId: String,
    val journalpostId: String,
    val fnr: String? = null,
    val aktorId: String? = null,
    val dokumentInfoId: String? = null,
    val datoOpprettet: OffsetDateTime? = null,
    val oppgaveId: Int? = null,
    val ferdigstilt: Boolean = false,
    val papirSmRegistrering: PapirSmRegistering,
    val utfall: String? = null,
    val ferdigstiltAv: String? = null,
    val datoFerdigstilt: OffsetDateTime? = null,
    val avvisningsgrunn: String? = null,
)
