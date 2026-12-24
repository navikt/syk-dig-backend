rootProject.name = "syk-dig-backend"

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://github-package-registry-mirror.gc.nav.no/cached/maven-release")
    }
    versionCatalogs {
        create("ktorLibs").from("io.ktor:ktor-version-catalog:3.6.2")
        create("tsmKtorLibs").from("no.nav.tsm:ktor-version-catalog:1.3.13")
    }
}
