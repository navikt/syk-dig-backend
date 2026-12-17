package no.nav.tsm.plugins

import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import no.nav.tsm.core.Environment
import no.nav.tsm.core.db.Database

fun Application.configureDatabase(): Database {
    val env: Environment by dependencies
    dependencies {
        provide<Database> { Database(env.databaseUrl, env.databaseUsername, env.databasePassword) }
    }
    val db: Database by dependencies
    db.flyway.migrate()
    return db
}
