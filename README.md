# syk-dig-backend
[![Deploy to dev and prod](https://github.com/navikt/syk-dig-backend/actions/workflows/deploy.yml/badge.svg)](https://github.com/navikt/syk-dig-backend/actions/workflows/deploy.yml)

This project contains the application code and infrastructure for syk-dig-backend

## Technologies used
* Kotlin
* Ktor
* GraphQL Java
* Gradle
* JUnit

## Requirements for developing the application
#### Java
Make sure you have the Java JDK 25 installed
You can check which version you have installed using this command:
``` bash
java -version
```
or install it: https://sdkman.io/

#### Docker
Make sure you have docker installed using this command:
You can check which version you have installed using this command:
``` bash
docker --version
```
or install it: https://docs.docker.com/engine/install/



## Getting started
### Building the application
#### Compile and package application
To build locally and run the integration tests you can simply run 
``` bash
./gradlew test shadowJar
```
or  on windows 
`gradlew.bat test shadowJar`

The executable JAR is `build/libs/app.jar`. Run it with `java -jar build/libs/app.jar`
or use `./gradlew run`. Netty's `EngineMain` loads [application.conf](src/main/resources/application.conf)
and listens on port 8080 by default (`APPLICATION_PORT`).
`application.conf` maps NAIS environment variables to Ktor configuration.
[Environment.kt](src/main/kotlin/no/nav/tsm/core/Environment.kt) reads that configuration
into typed settings for the application, PostgreSQL, Kafka, authentication and downstream services.
Integration tests use the same mapping with Testcontainers.

TSM's `EntraAuthConfig` receives `AZURE_OPENID_CONFIG_ISSUER`, `AZURE_OPENID_CONFIG_JWKS_URI`
and `AZURE_APP_CLIENT_ID`. The JWT verifier requires `preferred_username` and `NAVident`.
Missing groups grant no group-based access.

The TSM Ktor Texas client requests application tokens from `NAIS_TOKEN_ENDPOINT`.
Delegated calls use `NAIS_TOKEN_EXCHANGE_ENDPOINT` with the authenticated user's token.
Texas handles caching. Downstream targets use `cluster.namespace.application`, including
the target cluster for calls from GCP to FSS.

Ktor uses `Traceparent` or `X-Request-Id` for the log field `x_request_id` and forwards
it as `Nav-CallId` on authenticated downstream requests without an explicit correlation ID.
JSON logs also include `trace_id` and `span_id` when provided by OpenTelemetry.

Kafka consumers use TSM's typed `onRecord` handlers. The application keeps its own
polling loop to preserve each group's `none` or `latest` offset reset policy and
commit offsets only after successful handling. Client IDs use `NAIS_POD_NAME` (falling
back to `NAIS_APP_NAME`) and the group or topic. The `source-app` and `source-namespace`
headers identify the application and namespace, not the pod.

`POST /api/graphql` and `GET /api/document/...` require a bearer token. The health
probe (`/internal/health`), Prometheus metrics (`/internal/prometheus`) and GraphQL
schema (`/schema.json`) are public.

The service also exposes the standard TSM monitoring paths:

* `/internal/health/alive` checks that the Kafka consumers and postcode job are running.
* `/internal/health/ready` also checks PostgreSQL, just like `/internal/health`.
* `/internal/metrics` exposes the same Prometheus registry as `/internal/prometheus`.

#### Creating a docker image
Creating a docker image should be as simple as
``` bash 
docker build -t syk-dig-backend .
```

#### Running a docker image
``` bash
docker run --rm -it --env-file /path/to/local.env -p 8080:8080 syk-dig-backend
```

### Upgrading the Gradle wrapper version to latest
``` bash
./gradlew :wrapper --gradle-version latest
```

### GraphQL
Generate GraphQL classes 
```
./gradlew generateJava
```

### Contact

This project is maintained by [CODEOWNERS](CODEOWNERS)

Questions and/or feature requests? Please create an [issue](https://github.com/navikt/syk-dig-backend/issues)

If you work in [@navikt](https://github.com/navikt) you can reach us at the Slack
channel [#team-sykmelding](https://nav-it.slack.com/archives/CMA3XV997)
