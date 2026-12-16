package no.nav.sykdig

import no.nav.sykdig.shared.config.kafka.AivenKafkaConfig

class Environment(private val values: Map<String, String> = System.getenv()) {
    private fun required(name: String) =
        requireNotNull(values[name]?.takeIf { it.isNotBlank() }) {
            "Missing environment variable $name"
        }

    private fun endpoint(name: String, target: String = "${name}_CLIENT_ID") =
        ServiceEndpoint(required("${name}_URL").trimEnd('/'), "api://${required(target)}/.default")

    val applicationPort = values["APPLICATION_PORT"]?.toInt() ?: 8080
    val appName = required("NAIS_APP_NAME")
    val namespace = required("NAIS_NAMESPACE")
    val cluster = required("NAIS_CLUSTER_NAME")
    val electorPath = required("ELECTOR_PATH")

    val databaseUrl =
        "jdbc:postgresql://${required("DB_HOST")}:${required("DB_PORT")}/${required("DB_DATABASE")}?reWriteBatchedInserts=true&socketTimeout=30"
    val databaseUsername = required("DB_USERNAME")
    val databasePassword = required("DB_PASSWORD")

    val jwtIssuer = required("AZURE_OPENID_CONFIG_ISSUER")
    val jwkKeysUrl = required("AZURE_OPENID_CONFIG_JWKS_URI")
    val azureTokenEndpoint = required("AZURE_OPENID_CONFIG_TOKEN_ENDPOINT")
    val azureAppClientId = required("AZURE_APP_CLIENT_ID")
    val azureAppClientSecret = required("AZURE_APP_CLIENT_SECRET")
    val korrigeringGroupId = required("SYKMELDING_KORIGERING_GROUP_ID")
    val nasjonalGroupId = required("SYKMELDING_NASJONAL_GROUP_ID")
    val utlandGroupId = required("SYKMELDING_UTLAND_GROUP_ID")

    val saf = endpoint("SAF")
    val pdl = endpoint("PDL")
    val kodeverk = endpoint("KODEVERK")
    val dokarkiv = endpoint("DOKARKIV")
    val oppgave = endpoint("OPPGAVE")
    val helsenett = endpoint("HELSENETT")
    val smtss = endpoint("SMTSS")
    val syfosmregler = endpoint("SYFOSMREGLER")
    val tilgangsmaskin = endpoint("TILGANGSMASKIN", "TILGANGSMASKIN_SCOPE")

    val oppgaveTopic = required("OPPGAVE_TOPIC")
    val smregTopic = required("SMREG_TOPIC")
    val kafka =
        AivenKafkaConfig(
            kafkaBrokers = required("KAFKA_BROKERS"),
            kafkaSecurityProtocol = values["KAFKA_SECURITY_PROTOCOL"] ?: "SSL",
            kafkaTruststorePath = values.getValue("KAFKA_TRUSTSTORE_PATH"),
            kafkaCredstorePassword = values.getValue("KAFKA_CREDSTORE_PASSWORD"),
            kafkaKeystorePath = values.getValue("KAFKA_KEYSTORE_PATH"),
        )
}

data class ServiceEndpoint(val url: String, val scope: String)
