package no.nav.tsm.modules.nasjonal.db.models

import java.time.OffsetDateTime
import java.util.*
import no.nav.tsm.core.common.Sykmelding

data class NasjonalSykmeldingDAO(
    val id: UUID? = null,
    val sykmeldingId: String,
    val sykmelding: Sykmelding,
    val timestamp: OffsetDateTime,
    val ferdigstiltAv: String?,
    val datoFerdigstilt: OffsetDateTime?,
)
