package no.nav.tsm.modules.utenlandsk.db

import java.util.UUID
import no.nav.tsm.core.db.Database
import no.nav.tsm.core.utils.applog
import no.nav.tsm.modules.utenlandsk.poststed.PostInformasjon

class PoststedRepository(private val db: Database) {
    private val log = applog()

    suspend fun getPoststed(postnummer: String): String? =
        db.query("SELECT poststed FROM postinformasjon WHERE postnummer = ?", postnummer) {
                it.getString("poststed")
            }
            .firstOrNull()

    suspend fun oppdaterPoststed(
        oppdatertPostinformasjon: List<PostInformasjon>,
        sporingsId: UUID,
    ) =
        db.transaction {
            val existing = getAllePoststeder().associateBy { it.postnummer }
            val updated = oppdatertPostinformasjon.associateBy { it.postnummer }
            if (existing == updated) {
                log.info("Ingen endringer for $sporingsId, avslutter...")
                return@transaction
            }

            (existing.keys - updated.keys).forEach {
                db.update("DELETE FROM postinformasjon WHERE postnummer = ?", it)
            }
            updated.values
                .filter { existing[it.postnummer] != it }
                .forEach {
                    db.update(
                        """
                    INSERT INTO postinformasjon(postnummer, poststed) VALUES (?, ?)
                    ON CONFLICT (postnummer) DO UPDATE SET poststed = EXCLUDED.poststed
                    """,
                        it.postnummer,
                        it.poststed,
                    )
                }
        }

    suspend fun getAllePoststeder(): List<PostInformasjon> =
        db.query("SELECT postnummer, poststed FROM postinformasjon") {
            PostInformasjon(
                postnummer = it.getString("postnummer"),
                poststed = it.getString("poststed"),
            )
        }
}
