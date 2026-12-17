package no.nav.tsm.modules.utenlandsk.domain

import java.time.OffsetDateTime
import java.util.UUID
import no.nav.tsm.core.common.JournalpostReferanse

data class OppgaveDbModel(
    val oppgaveId: String,
    val fnr: String,
    override val journalpostId: String,
    override val dokumentInfoId: String?,
    val dokumenter: List<DokumentDbModel>,
    val opprettet: OffsetDateTime,
    val ferdigstilt: OffsetDateTime?,
    val tilbakeTilGosys: Boolean,
    val avvisingsgrunn: String?,
    val sykmeldingId: UUID,
    val type: String,
    val sykmelding: SykmeldingUnderArbeid?,
    val endretAv: String,
    val timestamp: OffsetDateTime,
    val source: String,
) : JournalpostReferanse

data class DokumentDbModel(val dokumentInfoId: String, val tittel: String)
