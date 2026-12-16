package no.nav.sykdig.shared.config

import com.netflix.graphql.types.errors.TypedGraphQLError
import graphql.GraphQLError
import graphql.execution.DataFetcherExceptionHandler
import graphql.execution.DataFetcherExceptionHandlerParameters
import graphql.execution.DataFetcherExceptionHandlerResult
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import no.nav.sykdig.shared.applog
import no.nav.sykdig.shared.exceptions.ClientException
import no.nav.sykdig.shared.exceptions.IkkeTilgangException

class CustomDataFetchingExceptionHandler : DataFetcherExceptionHandler {
    val logger = applog()

    override fun handleException(
        handlerParameters: DataFetcherExceptionHandlerParameters
    ): CompletableFuture<DataFetcherExceptionHandlerResult> {
        // When handling the exceptions on for GQL, because we are hiding any internal exceptions
        // from the client, we need to log them
        val exception =
            handlerParameters.exception.let {
                if (it is CompletionException) it.cause ?: it else it
            }
        return when (exception) {
            is ClientException -> {
                logger.warn(exception.message, exception)
                val graphqlError = TypedGraphQLError.newBuilder().message(exception.message).build()
                val result: DataFetcherExceptionHandlerResult =
                    DataFetcherExceptionHandlerResult.newResult().error(graphqlError).build()

                CompletableFuture.completedFuture(result)
            }
            is IkkeTilgangException -> {
                logger.warn(exception.message, exception)
                handleNoAccess(handlerParameters)
            }

            else -> {
                logger.error(exception.message, exception)
                val graphqlError =
                    TypedGraphQLError.newInternalErrorBuilder()
                        .message("En ukjent feil har oppstått. Vennligst prøv igjen senere.")
                        .build()
                val result: DataFetcherExceptionHandlerResult =
                    DataFetcherExceptionHandlerResult.newResult().error(graphqlError).build()

                CompletableFuture.completedFuture(result)
            }
        }
    }

    private fun handleNoAccess(
        handlerParameters: DataFetcherExceptionHandlerParameters
    ): CompletableFuture<DataFetcherExceptionHandlerResult> {
        val debugInfo: MutableMap<String, Any> = HashMap()
        debugInfo["tilgang"] = "false"
        val graphqlError: GraphQLError =
            TypedGraphQLError.newPermissionDeniedBuilder()
                .message("Innlogget bruker har ikke tilgang")
                .debugInfo(debugInfo)
                .path(handlerParameters.path)
                .build()
        val result: DataFetcherExceptionHandlerResult =
            DataFetcherExceptionHandlerResult.newResult().error(graphqlError).build()
        return CompletableFuture.completedFuture(result)
    }
}
