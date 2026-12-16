package no.nav.sykdig

import kotlinx.coroutines.runBlocking
import no.nav.sykdig.nasjonal.db.NasjonalOppgaveRepository
import no.nav.sykdig.nasjonal.db.NasjonalSykmeldingRepository
import no.nav.sykdig.nasjonal.services.NasjonalDbService
import no.nav.sykdig.shared.Database
import no.nav.sykdig.utenlandsk.db.JournalpostSykmeldingRepository
import no.nav.sykdig.utenlandsk.db.OppgaveRepository
import org.junit.jupiter.api.BeforeEach
import org.testcontainers.postgresql.PostgreSQLContainer

abstract class IntegrationTest {
    protected val nasjonalOppgaveRepository = NasjonalOppgaveRepository(db)
    protected val nasjonalSykmeldingRepository = NasjonalSykmeldingRepository(db)
    protected val nasjonalDbService =
        NasjonalDbService(nasjonalOppgaveRepository, nasjonalSykmeldingRepository)
    protected val oppgaveRepository = OppgaveRepository(db)
    protected val journalpostSykmeldingRepository = JournalpostSykmeldingRepository(db)

    @BeforeEach
    fun clearDatabase() =
        runBlocking<Unit> {
            db.update(
                "TRUNCATE sykmelding, oppgave, postinformasjon, journalpost_sykmelding, nasjonal_sykmelding, nasjonal_manuelloppgave"
            )
        }

    companion object {

        val postgres =
            PostgreSQLContainer("postgres:15-alpine")
                .withUsername("postgres")
                .withPassword("postgres")
                .withDatabaseName("postgres")
                .withUrlParam("reWriteBatchedInserts", "true")
                .withCommand("postgres", "-c", "wal_level=logical")
                .apply { start() }

        val db =
            Database(postgres.jdbcUrl, postgres.username, postgres.password).apply {
                flyway.migrate()
            }
    }
}
