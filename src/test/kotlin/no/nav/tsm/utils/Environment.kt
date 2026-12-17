package no.nav.tsm.utils

import com.typesafe.config.ConfigFactory
import com.typesafe.config.ConfigResolveOptions
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.config.HoconApplicationConfig

internal fun testApplicationConfig(
    overrides: MutableMap<String, String>.() -> Unit = {}
): ApplicationConfig {
    val variables = buildMap {
        put("NAIS_APP_NAME", "syk-dig-backend")
        put("NAIS_NAMESPACE", "teamsykmelding")
        put("NAIS_CLUSTER_NAME", "dev-gcp")
        put("ELECTOR_PATH", "dont_look_for_leader")
        put("DB_HOST", "localhost")
        put("DB_PORT", "5432")
        put("DB_DATABASE", "syk-dig-backend")
        put("DB_USERNAME", "test")
        put("DB_PASSWORD", "test")
        put("AZURE_APP_CLIENT_ID", "syk-dig-backend")
        put("AZURE_OPENID_CONFIG_ISSUER", "issuer")
        put("AZURE_OPENID_CONFIG_JWKS_URI", "https://issuer.invalid/keys")
        put("NAIS_TOKEN_ENDPOINT", "http://texas/token")
        put("NAIS_TOKEN_INTROSPECTION_ENDPOINT", "http://texas/introspect")
        put("NAIS_TOKEN_EXCHANGE_ENDPOINT", "http://texas/exchange")
        put("SYKMELDING_KORIGERING_GROUP_ID", "korrigering")
        put("SYKMELDING_NASJONAL_GROUP_ID", "nasjonal")
        put("SYKMELDING_UTLAND_GROUP_ID", "utland")
        put("KAFKA_BROKERS", "localhost:9092")
        put("KAFKA_TRUSTSTORE_PATH", "")
        put("KAFKA_KEYSTORE_PATH", "")
        put("KAFKA_CREDSTORE_PASSWORD", "")
        put("OPPGAVE_TOPIC", "oppgave")
        put("SMREG_TOPIC", "smreg")
        put("TILGANGSMASKIN_SCOPE", "dev-gcp.tilgangsmaskin.populasjonstilgangskontroll")
        put("TILGANGSMASKIN_URL", "http://tilgangsmaskin")
        listOf(
                "SAF",
                "PDL",
                "KODEVERK",
                "DOKARKIV",
                "OPPGAVE",
                "HELSENETT",
                "SMTSS",
                "SYFOSMREGLER",
            )
            .forEach {
                put("${it}_URL", "http://${it.lowercase()}")
                put("${it}_CLIENT_ID", "dev-gcp.test.${it.lowercase()}")
            }
        overrides()
    }
    return HoconApplicationConfig(
        ConfigFactory.parseResources("application.conf")
            .withFallback(ConfigFactory.parseMap(variables))
            .resolve(ConfigResolveOptions.noSystem())
    )
}
