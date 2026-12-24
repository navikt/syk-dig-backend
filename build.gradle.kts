import com.netflix.graphql.dgs.codegen.gradle.GenerateJavaTask
import com.diffplug.gradle.spotless.SpotlessExtension

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(ktorLibs.plugins.ktor)
    alias(libs.plugins.dgs.codegen)
    alias(libs.plugins.shadow)
    alias(libs.plugins.spotless)
}

group = "no.nav.tsm"
version = "1.0.0"

application {
    mainClass = "io.ktor.server.netty.EngineMain"
}

kotlin {
    jvmToolchain(libs.versions.jvmVersion.get().toInt())
}

configurations.implementation {
    exclude(group = "dev.hayden", module = "khealth")
}

dependencies {
    implementation(ktorLibs.server.core)
    implementation(ktorLibs.server.di)
    implementation(ktorLibs.server.netty)
    implementation(ktorLibs.server.auth.jwt)
    implementation(ktorLibs.server.callId)
    implementation(ktorLibs.server.callLogging)
    implementation(ktorLibs.server.contentNegotiation)
    implementation(ktorLibs.server.defaultHeaders)
    implementation(ktorLibs.serialization.jackson3)
    implementation(ktorLibs.server.statusPages)
    implementation(ktorLibs.server.metrics.micrometer)
    implementation(ktorLibs.client.core)
    implementation(ktorLibs.client.apache5)
    implementation(ktorLibs.client.callId)
    implementation(ktorLibs.client.contentNegotiation)
    implementation(libs.coroutines)
    implementation(libs.graphql.java)
    implementation(libs.graphql.extended.scalars)
    implementation(libs.graphql.error.types)
    implementation(libs.jackson.kotlin)
    implementation(kotlin("reflect"))

    implementation(tsmKtorLibs.core)
    implementation(tsmKtorLibs.auth)
    implementation(tsmKtorLibs.kafka)
    implementation(libs.tsm.diagnoser)
    implementation(libs.syfo.xmlfellesformat)
    implementation(libs.syfo.sm2013)
    implementation(libs.syfo.kith.hodemelding)
    implementation(libs.jaxb.api)
    implementation(libs.jaxb.runtime)
    implementation(libs.jaxb.activation)
    implementation(libs.jaxb.time.adapters)

    implementation(libs.postgresql)
    implementation(libs.hikari)
    implementation(libs.flyway.core)
    implementation(libs.flyway.postgres)
    implementation(libs.kafka.client)

    implementation(libs.micrometer.prometheus)
    implementation(libs.logback.classic)
    implementation(libs.logback.encoder)
    implementation(libs.otel.annotations)

    testImplementation(ktorLibs.server.testHost)
    testImplementation(ktorLibs.client.mock)
    testImplementation(tsmKtorLibs.kafka.test)
    testImplementation(libs.testcontainers.core)
    testImplementation(libs.testcontainers.postgresql)
    testImplementation(libs.testcontainers.kafka)
    testImplementation(libs.mockk)
    testImplementation(libs.kluent)
    testImplementation(libs.mockito.kotlin)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(kotlin("test-junit5"))
}

tasks {

    shadowJar {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
        mergeServiceFiles()
        val mergedMetadata = listOf(
            "META-INF/LICENSE",
            "META-INF/LICENSE.txt",
            "META-INF/NOTICE",
            "META-INF/NOTICE.txt",
            "META-INF/DEPENDENCIES",
            "META-INF/io.netty.versions.properties",
        )
        mergedMetadata.forEach { append(it) }
        filesNotMatching(mergedMetadata + listOf("META-INF/services/**", "META-INF/*.kotlin_module")) {
            duplicatesStrategy = DuplicatesStrategy.EXCLUDE
        }
        failOnDuplicateEntries = true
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
        kotlin {
            targetExclude("build/generated/**")
            ktfmt(libs.versions.ktfmt.get()).kotlinlangStyle()
        }
        check {
            dependsOn("spotlessApply")
        }
    }
}
