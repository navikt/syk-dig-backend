import com.netflix.graphql.dgs.codegen.gradle.GenerateJavaTask
import com.diffplug.gradle.spotless.SpotlessExtension

plugins {
    application
    kotlin("jvm") version "2.4.21"
    id("com.netflix.dgs.codegen") version "8.6.0"
    id("com.gradleup.shadow") version "9.6.1"
    id("com.diffplug.spotless") version "8.12.0"
}

group = "no.nav.sykdig"
version = "1.0.0"
java.sourceCompatibility = JavaVersion.VERSION_25
kotlin.compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25)

application {
    mainClass.set("no.nav.sykdig.SykDigBackendApplicationKt")
}

repositories {
    mavenCentral()
    maven {
        url = uri("https://github-package-registry-mirror.gc.nav.no/cached/maven-release")
    }
}

val ktorVersion = "3.6.2"
val postgresVersion = "42.7.15"
val flywayVersion = "12.11.0"
val tsmDiagnoserVersion = "2026.1.13"
val testContainersVersion = "2.0.5"
val logstashLogbackEncoderVersion = "9.0"
val graphqlVersion = "26.1"
val kafkaClientsVersion = "4.4.0"
val syfoXmlCodegen = "2.0.1"
val jaxbApiVersion = "2.3.1"
val jaxbVersion = "2.4.0-b180830.0438"
val javaxActivationVersion = "1.1.1"
val javaTimeAdapterVersion = "1.1.3"
val opentelemetryVersion = "2.34.0"
val mockkVersion = "1.14.12"
val kluentVersion = "1.73"
val mockitoKotlinVersion = "6.4.0"

dependencies {
    implementation(platform("io.ktor:ktor-bom:$ktorVersion"))
    implementation("io.ktor:ktor-server-core")
    implementation("io.ktor:ktor-server-netty")
    implementation("io.ktor:ktor-server-auth-jwt")
    implementation("io.ktor:ktor-server-content-negotiation")
    implementation("io.ktor:ktor-server-default-headers")
    implementation("io.ktor:ktor-serialization-jackson3")
    implementation("io.ktor:ktor-server-status-pages")
    implementation("io.ktor:ktor-server-metrics-micrometer")
    implementation("io.ktor:ktor-client-core")
    implementation("io.ktor:ktor-client-apache5")
    implementation("io.ktor:ktor-client-content-negotiation")
    implementation("com.github.ben-manes.caffeine:caffeine:3.2.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    implementation("com.graphql-java:graphql-java:$graphqlVersion")
    implementation("com.graphql-java:graphql-java-extended-scalars:24.1")
    implementation("com.netflix.graphql.dgs:graphql-error-types:12.1.1")
    implementation("tools.jackson.module:jackson-module-kotlin:3.2.2")
    implementation(kotlin("reflect"))
    implementation("io.micrometer:micrometer-registry-prometheus:1.18.0")
    implementation("org.apache.kafka:kafka-clients:$kafkaClientsVersion")
    implementation("ch.qos.logback:logback-classic:1.6.6")
    implementation("net.logstash.logback:logstash-logback-encoder:$logstashLogbackEncoderVersion")
    implementation("org.postgresql:postgresql:$postgresVersion")
    implementation("com.zaxxer:HikariCP:7.1.0")
    implementation("org.flywaydb:flyway-core:$flywayVersion")
    implementation("org.flywaydb:flyway-database-postgresql:$flywayVersion")
    implementation("no.nav.helse.xml:xmlfellesformat:$syfoXmlCodegen")
    implementation("no.nav.helse.xml:sm2013:$syfoXmlCodegen")
    implementation("no.nav.helse.xml:kith-hodemelding:$syfoXmlCodegen")
    implementation("no.nav.tsm:diagnoser:$tsmDiagnoserVersion")
    implementation("javax.xml.bind:jaxb-api:$jaxbApiVersion")
    implementation("org.glassfish.jaxb:jaxb-runtime:$jaxbVersion")
    implementation("javax.activation:activation:$javaxActivationVersion")
    implementation("com.migesok:jaxb-java-time-adapters:$javaTimeAdapterVersion")
    implementation("io.opentelemetry.instrumentation:opentelemetry-instrumentation-annotations:$opentelemetryVersion")

    testImplementation("io.ktor:ktor-server-test-host")
    testImplementation("io.ktor:ktor-client-mock")
    testImplementation("org.testcontainers:testcontainers:$testContainersVersion")
    testImplementation("org.testcontainers:testcontainers-postgresql:$testContainersVersion")
    testImplementation("org.testcontainers:testcontainers-kafka:$testContainersVersion")
    testImplementation("io.mockk:mockk:$mockkVersion")
    testImplementation("org.amshove.kluent:kluent:$kluentVersion")
    testImplementation("org.mockito.kotlin:mockito-kotlin:$mockitoKotlinVersion")

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation(kotlin("test-junit5"))
}

tasks {

    shadowJar {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
        mergeServiceFiles {}
        archiveFileName.set("app.jar")
        isZip64 = true
    }

    test {
        useJUnitPlatform()
        testLogging {
            events("skipped", "failed")
            showStackTraces = true
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }

    withType<GenerateJavaTask> {
        packageName = "no.nav.sykdig.generated"
        generateClient = false
    }

    configure<SpotlessExtension> {
        kotlin { ktfmt("0.59").kotlinlangStyle() }
        check {
            dependsOn("spotlessApply")
        }
    }
}
