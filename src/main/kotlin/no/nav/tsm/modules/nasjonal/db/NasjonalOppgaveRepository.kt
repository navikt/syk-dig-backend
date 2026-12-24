package no.nav.tsm.modules.nasjonal.db

import java.sql.ResultSet
import java.time.OffsetDateTime
import java.util.UUID
import no.nav.tsm.core.db.Database
import no.nav.tsm.core.db.toPGObject
import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.modules.nasjonal.db.models.NasjonalManuellOppgaveDAO
import tools.jackson.module.kotlin.readValue

class NasjonalOppgaveRepository(private val db: Database) {
    suspend fun save(oppgave: NasjonalManuellOppgaveDAO): NasjonalManuellOppgaveDAO {
        val columns =
            """
            sykmelding_id, journalpost_id, fnr, aktor_id, dokument_info_id, dato_opprettet,
            oppgave_id, ferdigstilt, papir_sm_registrering, utfall, ferdigstilt_av,
            dato_ferdigstilt, avvisningsgrunn
        """
        val values =
            arrayOf(
                oppgave.sykmeldingId,
                oppgave.journalpostId,
                oppgave.fnr,
                oppgave.aktorId,
                oppgave.dokumentInfoId,
                oppgave.datoOpprettet,
                oppgave.oppgaveId,
                oppgave.ferdigstilt,
                oppgave.papirSmRegistrering.toPGObject(),
                oppgave.utfall,
                oppgave.ferdigstiltAv,
                oppgave.datoFerdigstilt,
                oppgave.avvisningsgrunn,
            )
        val parameters = values.joinToString { "?" }
        if (oppgave.id == null) {
            val id =
                db.query(
                        "INSERT INTO nasjonal_manuelloppgave ($columns) VALUES ($parameters) RETURNING id",
                        *values,
                    ) {
                        it.getObject("id", UUID::class.java)
                    }
                    .single()
            return oppgave.copy(id = id)
        }
        check(
            db.update(
                "UPDATE nasjonal_manuelloppgave SET ($columns) = ($parameters) WHERE id = ?",
                *values,
                oppgave.id,
            ) == 1
        ) {
            "Fant ikke oppgave med id ${oppgave.id}"
        }
        return oppgave
    }

    suspend fun findBySykmeldingId(sykmeldingId: String) =
        db.query(
                "SELECT * FROM nasjonal_manuelloppgave WHERE sykmelding_id = ?",
                sykmeldingId,
                map = ::oppgave,
            )
            .singleOrNull()

    suspend fun findByOppgaveId(oppgaveId: Int): NasjonalManuellOppgaveDAO? {
        val rows =
            db.query(
                "SELECT * FROM nasjonal_manuelloppgave WHERE oppgave_id = ?",
                oppgaveId,
                map = ::oppgave,
            )
        return if (rows.isEmpty()) null else rows.single()
    }

    suspend fun findAll() = db.query("SELECT * FROM nasjonal_manuelloppgave", map = ::oppgave)

    suspend fun deleteById(id: UUID) =
        db.update("DELETE FROM nasjonal_manuelloppgave WHERE id = ?", id)

    suspend fun deleteBySykmeldingId(sykmeldingId: String) =
        db.update("DELETE FROM nasjonal_manuelloppgave WHERE sykmelding_id = ?", sykmeldingId)

    private fun oppgave(row: ResultSet) =
        NasjonalManuellOppgaveDAO(
            id = row.getObject("id", UUID::class.java),
            sykmeldingId = row.getString("sykmelding_id"),
            journalpostId = row.getString("journalpost_id"),
            fnr = row.getString("fnr"),
            aktorId = row.getString("aktor_id"),
            dokumentInfoId = row.getString("dokument_info_id"),
            datoOpprettet = row.getObject("dato_opprettet", OffsetDateTime::class.java),
            oppgaveId = row.getObject("oppgave_id", Int::class.javaObjectType),
            ferdigstilt = row.getBoolean("ferdigstilt"),
            papirSmRegistrering = jsonMapper.readValue(row.getString("papir_sm_registrering")),
            utfall = row.getString("utfall"),
            ferdigstiltAv = row.getString("ferdigstilt_av"),
            datoFerdigstilt = row.getObject("dato_ferdigstilt", OffsetDateTime::class.java),
            avvisningsgrunn = row.getString("avvisningsgrunn"),
        )
}
