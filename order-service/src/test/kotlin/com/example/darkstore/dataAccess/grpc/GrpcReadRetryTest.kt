package com.example.darkstore.dataAccess.grpc

import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class GrpcReadRetryTest {
    @Test
    fun `transient unavailable recovers on third attempt`() {
        var attempts = 0
        val result =
            runBlocking {
                retryGrpcRead {
                    attempts++
                    if (attempts < 3) throw Status.UNAVAILABLE.asException()
                    "ok"
                }
            }
        assertEquals("ok", result)
        assertEquals(3, attempts)
    }

    @Test
    fun `unavailable is retried at most twice`() {
        var attempts = 0
        val error =
            assertThrows<StatusRuntimeException> {
                runBlocking {
                    retryGrpcRead<Unit> {
                        attempts++
                        throw Status.UNAVAILABLE.asRuntimeException()
                    }
                }
            }
        assertEquals(3, attempts)
        assertEquals(Status.Code.UNAVAILABLE, error.status.code)
    }

    @Test
    fun `non transient errors are not retried`() {
        for (status in listOf(Status.NOT_FOUND, Status.INVALID_ARGUMENT, Status.DEADLINE_EXCEEDED, Status.PERMISSION_DENIED)) {
            var attempts = 0
            val error =
                assertThrows<StatusException> {
                    runBlocking {
                        retryGrpcRead<Unit> {
                            attempts++
                            throw status.asException()
                        }
                    }
                }
            assertEquals(1, attempts)
            assertEquals(status.code, error.status.code)
        }
    }

    @Test
    fun `cancellation is propagated without retry`() {
        var attempts = 0
        val cancellation = CancellationException("cancelled")
        val error =
            assertThrows<CancellationException> {
                runBlocking {
                    retryGrpcRead<Unit> {
                        attempts++
                        throw cancellation
                    }
                }
            }
        assertEquals("cancelled", error.message)
        assertEquals(1, attempts)
    }
}
