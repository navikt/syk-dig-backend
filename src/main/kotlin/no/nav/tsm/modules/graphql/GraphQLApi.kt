package no.nav.tsm.modules.graphql

import graphql.ExecutionInput
import graphql.ExecutionResult
import graphql.GraphQL
import graphql.introspection.IntrospectionQuery
import graphql.language.UnionTypeDefinition
import graphql.scalars.ExtendedScalars
import graphql.schema.DataFetchingEnvironment
import graphql.schema.idl.RuntimeWiring
import graphql.schema.idl.SchemaGenerator
import graphql.schema.idl.SchemaParser
import graphql.schema.idl.TypeDefinitionRegistry
import graphql.schema.idl.TypeRuntimeWiring
import graphql.schema.idl.TypeRuntimeWiring.newTypeWiring
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.future.await
import kotlinx.coroutines.future.future
import kotlinx.coroutines.supervisorScope
import no.nav.sykdig.generated.DgsConstants.MATRIKKELADRESSE
import no.nav.sykdig.generated.DgsConstants.MUTATION
import no.nav.sykdig.generated.DgsConstants.QUERY
import no.nav.sykdig.generated.DgsConstants.VEGADRESSE
import no.nav.tsm.core.auth.withUser
import no.nav.tsm.core.exceptions.ClientException
import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.modules.dokarkiv.api.DocumentMutation
import no.nav.tsm.modules.nasjonal.api.NasjonalOppgaveDataFetcher
import no.nav.tsm.modules.utenlandsk.api.JournalpostDataFetcher
import no.nav.tsm.modules.utenlandsk.api.UtenlandskOppgaveDataFetcher
import no.nav.tsm.modules.utenlandsk.poststed.api.AdresseDataFetchers

data class GraphQLRequest(
    val query: String,
    val variables: Map<String, Any?>? = null,
    val operationName: String? = null,
)

fun Route.graphQLRoute(api: GraphQLApi) {
    post("/api/graphql") {
        val request = call.receive<GraphQLRequest>()
        val result = call.withUser { api.execute(request, call.request.headers["X-Pasient-Fnr"]) }
        call.respond(result.toSpecification())
    }
}

class GraphQLApi(
    private val utenlandsk: UtenlandskOppgaveDataFetcher,
    private val nasjonal: NasjonalOppgaveDataFetcher,
    private val journalpost: JournalpostDataFetcher,
    private val documentMutation: DocumentMutation,
    private val adresse: AdresseDataFetchers,
) {
    private val graphQL = createGraphQL()

    suspend fun execute(request: GraphQLRequest, pasientFnr: String? = null): ExecutionResult =
        supervisorScope {
            val input =
                ExecutionInput.newExecutionInput()
                    .query(request.query)
                    .operationName(request.operationName)
                    .variables(request.variables.orEmpty())
                    .graphQLContext { context ->
                        context.put(CoroutineScope::class.java, this@supervisorScope)
                        pasientFnr?.let { context.put("pasient_fnr", it) }
                    }
                    .build()
            graphQL.executeAsync(input).await()
        }

    val schemaJson by lazy {
        graphQL.execute(IntrospectionQuery.INTROSPECTION_QUERY).toSpecification()
    }

    private fun createGraphQL(): GraphQL {
        val definitions = TypeDefinitionRegistry()
        val parser = SchemaParser()
        val schemas =
            listOf(
                "schema",
                "oppgave",
                "nasjonaloppgave",
                "lagre-nasjonal-oppgave",
                "journalpost",
                "person",
                "document",
                "sykmelder",
                "validation-result",
            )
        schemas.forEach { name ->
            val stream = checkNotNull(javaClass.getResourceAsStream("/schema/$name.graphqls"))
            stream.use { definitions.merge(parser.parse(it)) }
        }
        val wiring =
            RuntimeWiring.newRuntimeWiring()
                .scalar(ExtendedScalars.Date)
                .scalar(ExtendedScalars.DateTime)
                .scalar(ExtendedScalars.UUID)
                .type(queries())
                .type(mutations())
                .type(
                    newTypeWiring(VEGADRESSE.TYPE_NAME)
                        .fetch(VEGADRESSE.Poststed, adresse::vegadressePoststed)
                )
                .type(
                    newTypeWiring(MATRIKKELADRESSE.TYPE_NAME)
                        .fetch(MATRIKKELADRESSE.Poststed, adresse::matrikkeladressePoststed)
                )
        definitions.getTypes(UnionTypeDefinition::class.java).forEach { union ->
            wiring.type(
                newTypeWiring(union.name).typeResolver { env ->
                    env.schema.getObjectType(
                        checkNotNull(env.getObject<Any>()).javaClass.simpleName
                    )
                }
            )
        }
        val schema = SchemaGenerator().makeExecutableSchema(definitions, wiring.build())
        return GraphQL.newGraphQL(schema)
            .defaultDataFetcherExceptionHandler(CustomDataFetchingExceptionHandler())
            .build()
    }

    private fun queries() =
        newTypeWiring(QUERY.TYPE_NAME)
            .fetch(QUERY.Oppgave) { utenlandsk.getOppgave(input("oppgaveId")) }
            .fetch(QUERY.DigitalisertSykmelding) {
                utenlandsk.getDigitalisertSykmelding(input("sykmeldingId"))
            }
            .fetch(QUERY.Journalpost) { journalpost.getJournalpostById(input("id")) }
            .fetch(QUERY.NasjonalOppgave) { nasjonal.getNasjonalOppgave(input("oppgaveId")) }
            .fetch(QUERY.NasjonalFerdigstiltOppgave) {
                nasjonal.getFerdigstiltNasjonalOppgave(input("sykmeldingId"))
            }
            .fetch(QUERY.Sykmelder) { nasjonal.getSykmelder(input("hprNummer")) }
            .fetch(QUERY.PasientNavn) {
                nasjonal.getPasientNavn(
                    graphQlContext.get<String>("pasient_fnr")
                        ?: throw ClientException("Mangler X-Pasient-Fnr")
                )
            }

    private fun mutations() =
        newTypeWiring(MUTATION.TYPE_NAME)
            .fetch(MUTATION.Lagre) {
                utenlandsk.lagreOppgave(
                    input("oppgaveId"),
                    input("enhetId"),
                    input("values"),
                    input("status"),
                )
            }
            .fetch(MUTATION.OppgaveTilbakeTilGosys) {
                utenlandsk.oppgaveTilbakeTilGosys(input("oppgaveId"), input("navEnhet"))
            }
            .fetch(MUTATION.Avvis) {
                utenlandsk.avvis(
                    input("oppgaveId"),
                    input("avvisningsgrunn"),
                    input("enhetId"),
                    getArgument("avvisningsgrunnAnnet"),
                )
            }
            .fetch(MUTATION.Dokument) {
                documentMutation.oppdaterDokumentTittel(
                    input("oppgaveId"),
                    input("dokumentInfoId"),
                    input("tittel"),
                )
            }
            .fetch(MUTATION.SykmeldingFraJournalpost) {
                journalpost.createSykmelding(
                    input("journalpostId"),
                    input("norsk"),
                    getArgument("navEnhet"),
                )
            }
            .fetch(MUTATION.OppdaterDigitalisertSykmelding) {
                utenlandsk.oppdaterSykmelding(input("sykmeldingId"), input("values"))
            }
            .fetch(MUTATION.LagreNasjonalOppgave) {
                nasjonal.lagreNasjonalOppgave(
                    input("oppgaveId"),
                    input("navEnhet"),
                    input("sykmeldingValues"),
                    input("status"),
                )
            }
            .fetch(MUTATION.OppgaveTilbakeTilGosysNasjonal) {
                nasjonal.sendOppgaveTilGosys(input("oppgaveId"), input("navEnhet"))
            }
            .fetch(MUTATION.AvvisNasjonalOppgave) {
                nasjonal.avvisOppgave(
                    input("oppgaveId"),
                    getArgument("avvisningsgrunn"),
                    input("navEnhet"),
                )
            }
}

private fun TypeRuntimeWiring.Builder.fetch(
    field: String,
    resolve: suspend DataFetchingEnvironment.() -> Any?,
): TypeRuntimeWiring.Builder =
    dataFetcher(field) { env ->
        val scope = checkNotNull(env.graphQlContext.get<CoroutineScope>(CoroutineScope::class.java))
        scope.future { env.resolve() }
    }

private inline fun <reified T : Any> DataFetchingEnvironment.input(name: String): T {
    val value = getArgument<Any>(name) ?: throw ClientException("Mangler argument: $name")
    return if (value is T) value else jsonMapper.convertValue(value, T::class.java)
}
