package no.nav.tsm.modules.nasjonal.db

import java.time.OffsetDateTime
import java.util.UUID
import no.nav.tsm.core.db.Database
import no.nav.tsm.core.db.toPGObject
import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.modules.nasjonal.db.models.NasjonalSykmeldingDAO
import tools.jackson.module.kotlin.readValue

class NasjonalSykmeldingRepository(private val db: Database) {
    suspend fun save(sykmelding: NasjonalSykmeldingDAO): NasjonalSykmeldingDAO {
        val id =
            db.query(
                    """
            INSERT INTO nasjonal_sykmelding (sykmelding_id, sykmelding, timestamp, ferdigstilt_av, dato_ferdigstilt)
            VALUES (?, ?, ?, ?, ?) RETURNING id
            """,
                    sykmelding.sykmeldingId,
                    sykmelding.sykmelding.toPGObject(),
                    sykmelding.timestamp,
                    sykmelding.ferdigstiltAv,
                    sykmelding.datoFerdigstilt,
                ) {
                    it.getObject("id", UUID::class.java)
                }
                .single()
        return sykmelding.copy(id = id)
    }

    suspend fun findBySykmeldingId(sykmeldingId: String) =
        db.query("SELECT * FROM nasjonal_sykmelding WHERE sykmelding_id = ?", sykmeldingId) {
            NasjonalSykmeldingDAO(
                id = it.getObject("id", UUID::class.java),
                sykmeldingId = it.getString("sykmelding_id"),
                sykmelding = jsonMapper.readValue(it.getString("sykmelding")),
                timestamp = it.getObject("timestamp", OffsetDateTime::class.java),
                ferdigstiltAv = it.getString("ferdigstilt_av"),
                datoFerdigstilt = it.getObject("dato_ferdigstilt", OffsetDateTime::class.java),
            )
        }

    suspend fun deleteBySykmeldingId(sykmeldingId: String) =
        db.update("DELETE FROM nasjonal_sykmelding WHERE sykmelding_id = ?", sykmeldingId)
}
