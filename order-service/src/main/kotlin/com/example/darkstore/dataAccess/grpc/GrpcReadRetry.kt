package com.example.darkstore.dataAccess.grpc

import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import kotlinx.coroutines.delay

private const val MAX_ATTEMPTS = 3
private const val INITIAL_BACKOFF_MS = 100L

internal suspend fun <T> retryGrpcRead(call: suspend () -> T): T {
    repeat(MAX_ATTEMPTS - 1) { attempt ->
        try {
            return call()
        } catch (ex: Exception) {
            val isGrpcError = ex is StatusException || ex is StatusRuntimeException
            if (!isGrpcError || Status.fromThrowable(ex).code != Status.Code.UNAVAILABLE) {
                throw ex
            }
            delay(INITIAL_BACKOFF_MS * (attempt + 1))
        }
    }
    return call()
}
