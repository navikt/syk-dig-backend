package no.nav.tsm.modules.utenlandsk.db

import java.time.OffsetDateTime
import no.nav.tsm.core.db.Database
import no.nav.tsm.modules.utenlandsk.domain.JournalpostSykmelding

class JournalpostSykmeldingRepository(private val db: Database) {
    suspend fun insertJournalpostId(journalpostId: String): Int =
        db.update(
            "INSERT INTO journalpost_sykmelding (journalpost_id, created) VALUES (?, NOW()) ON CONFLICT DO NOTHING",
            journalpostId,
        )

    suspend fun getJournalpostSykmelding(journalpostId: String): JournalpostSykmelding? =
        db.query(
                """
            SELECT * FROM journalpost_sykmelding j WHERE j.journalpost_id = ?
              AND (EXISTS (SELECT 1 FROM oppgave WHERE journalpost_id = j.journalpost_id AND avvisings_grunn IS NULL)
                   OR NOT EXISTS (SELECT 1 FROM oppgave WHERE journalpost_id = j.journalpost_id))
            """,
                journalpostId,
            ) {
                JournalpostSykmelding(
                    journalpostId = it.getString("journalpost_id"),
                    created = it.getObject("created", OffsetDateTime::class.java),
                )
            }
            .firstOrNull()
}
