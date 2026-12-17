package no.nav.tsm.plugins

import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import no.nav.tsm.core.Environment
import no.nav.tsm.core.db.Database

fun Application.configureDatabase(): Database {
    val env: Environment by dependencies
    val postgres = env.postgres
    dependencies {
        provide<Database> { Database(postgres.jdbc, postgres.username, postgres.password) }
    }
    val db: Database by dependencies
    db.flyway.migrate()
    return db
}
