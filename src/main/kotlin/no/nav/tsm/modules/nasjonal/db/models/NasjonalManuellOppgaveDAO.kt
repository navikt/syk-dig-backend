package no.nav.tsm.modules.nasjonal.db.models

import java.time.OffsetDateTime
import java.util.*
import no.nav.tsm.core.common.JournalpostReferanse
import no.nav.tsm.modules.nasjonal.domain.PapirSmRegistering

data class NasjonalManuellOppgaveDAO(
    val id: UUID? = null,
    val sykmeldingId: String,
    override val journalpostId: String,
    val fnr: String? = null,
    val aktorId: String? = null,
    override val dokumentInfoId: String? = null,
    val datoOpprettet: OffsetDateTime? = null,
    val oppgaveId: Int? = null,
    val ferdigstilt: Boolean = false,
    val papirSmRegistrering: PapirSmRegistering,
    val utfall: String? = null,
    val ferdigstiltAv: String? = null,
    val datoFerdigstilt: OffsetDateTime? = null,
    val avvisningsgrunn: String? = null,
) : JournalpostReferanse
