package no.nav.tsm.modules.graphql

import io.ktor.server.application.Application
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import no.nav.tsm.core.auth.withUser
import no.nav.tsm.plugins.JWT_AUTH

fun Application.configureGraphQLModule() {
    dependencies { provide(GraphQLApi::class) }
    val api: GraphQLApi by dependencies
    routing { graphQLRoutes(api) }
}

private fun Route.graphQLRoutes(api: GraphQLApi) {
    get("/schema.json") { call.respond(api.schemaJson) }
    authenticate(JWT_AUTH) {
        post("/api/graphql") {
            val request = call.receive<GraphQLRequest>()
            val result =
                call.withUser { api.execute(request, call.request.headers["X-Pasient-Fnr"]) }
            call.respond(result.toSpecification())
        }
    }
}
