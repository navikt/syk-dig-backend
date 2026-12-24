package no.nav.tsm.core

import io.ktor.server.config.ApplicationConfig
import no.nav.tsm.core.kafka.AivenKafkaConfig
import no.nav.tsm.ktor.auth.entra.EntraAuthConfig
import no.nav.tsm.ktor.auth.texas.TexasConfiguration
import no.nav.tsm.ktor.auth.texas.TexasTarget
import no.nav.tsm.ktor.nais.RuntimeCluster

class Runtime(
    val env: RuntimeCluster,
    val name: String,
    val appName: String,
    val namespace: String,
    val electorPath: String,
)

class PostgresConfig(val jdbc: String, val username: String, val password: String)

class KafkaTopics(val oppgave: String, val smreg: String)

class GroupIds(val korrigering: String, val nasjonal: String, val utland: String)

class ExternalApi(
    val saf: ServiceEndpoint,
    val pdl: ServiceEndpoint,
    val kodeverk: ServiceEndpoint,
    val dokarkiv: ServiceEndpoint,
    val oppgave: ServiceEndpoint,
    val helsenett: ServiceEndpoint,
    val smtss: ServiceEndpoint,
    val syfosmregler: ServiceEndpoint,
    val tilgangsmaskin: ServiceEndpoint,
)

class Environment(
    val runtime: Runtime,
    val postgres: PostgresConfig,
    val kafka: AivenKafkaConfig,
    val topics: KafkaTopics,
    val entra: EntraAuthConfig,
    val groups: GroupIds,
    val texas: TexasConfiguration,
    val tokenExchangeEndpoint: String,
    val external: ExternalApi,
)

fun initializeEnvironment(config: ApplicationConfig): Environment {
    val cluster = config.required("app.runtime")
    val runtime =
        Runtime(
            env = RuntimeCluster.entries.find { it.nais == cluster } ?: RuntimeCluster.LOCAL,
            name = config.required("app.name"),
            appName = config.required("app.appName"),
            namespace = config.required("app.namespace"),
            electorPath = config.required("app.electorPath"),
        )
    val host = config.required("postgres.host")
    val port = config.required("postgres.port")
    val database = config.required("postgres.database")

    return Environment(
        runtime = runtime,
        postgres =
            PostgresConfig(
                jdbc =
                    "jdbc:postgresql://$host:$port/$database?reWriteBatchedInserts=true&socketTimeout=30",
                username = config.required("postgres.username"),
                password = config.required("postgres.password"),
            ),
        kafka =
            AivenKafkaConfig(
                clientId = runtime.name,
                kafkaBrokers = config.required("kafka.brokers"),
                kafkaSecurityProtocol = config.property("kafka.securityProtocol").getString(),
                kafkaTruststorePath = config.property("kafka.truststorePath").getString(),
                kafkaCredstorePassword = config.property("kafka.credstorePassword").getString(),
                kafkaKeystorePath = config.property("kafka.keystorePath").getString(),
            ),
        topics =
            KafkaTopics(
                oppgave = config.required("kafka.topics.oppgave"),
                smreg = config.required("kafka.topics.smreg"),
            ),
        entra =
            EntraAuthConfig().apply {
                audience = config.property("auth.entra.audience").getString()
                issuer = config.property("auth.entra.openid.issuer").getString()
                jwksUri = config.property("auth.entra.openid.jwks").getString()
            },
        groups =
            GroupIds(
                korrigering = config.required("auth.groups.korrigering"),
                nasjonal = config.required("auth.groups.nasjonal"),
                utland = config.required("auth.groups.utland"),
            ),
        texas =
            TexasConfiguration(
                tokenEndpoint = config.required("external.texas.tokenEndpoint"),
                introspectionEndpoint = config.required("external.texas.introspectionEndpoint"),
            ),
        tokenExchangeEndpoint = config.required("external.texas.tokenExchangeEndpoint"),
        external =
            ExternalApi(
                saf = config.endpoint("saf"),
                pdl = config.endpoint("pdl"),
                kodeverk = config.endpoint("kodeverk"),
                dokarkiv = config.endpoint("dokarkiv"),
                oppgave = config.endpoint("oppgave"),
                helsenett = config.endpoint("helsenett"),
                smtss = config.endpoint("smtss"),
                syfosmregler = config.endpoint("syfosmregler"),
                tilgangsmaskin = config.endpoint("tilgangsmaskin"),
            ),
    )
}

private fun ApplicationConfig.required(path: String): String =
    property(path).getString().also { require(it.isNotBlank()) { "Blank configuration: $path" } }

private fun ApplicationConfig.endpoint(name: String): ServiceEndpoint {
    val target = "external.$name.target"
    val parts = required(target).split('.', limit = 3)
    require(parts.size == 3 && parts.none(String::isBlank)) { "Invalid target in $target" }
    val (cluster, namespace, app) = parts
    return ServiceEndpoint(
        url = required("external.$name.url").trimEnd('/'),
        cluster =
            requireNotNull(TexasTarget.entries.find { it.nais == cluster }) {
                "Invalid cluster in $target"
            },
        namespace = namespace,
        app = app,
    )
}

data class ServiceEndpoint(
    val url: String,
    val cluster: TexasTarget,
    val namespace: String,
    val app: String,
) {
    val scope = "api://${cluster.nais}.$namespace.$app/.default"
}
