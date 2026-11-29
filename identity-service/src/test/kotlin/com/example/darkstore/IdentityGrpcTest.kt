package com.example.darkstore

import com.example.darkstore.contracts.identity.GetUserRequest
import com.example.darkstore.contracts.identity.IdentityRpcGrpcKt
import com.example.darkstore.presentation.grpc.GrpcServer
import io.grpc.ManagedChannelBuilder
import io.grpc.Status
import io.grpc.StatusException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID
import java.util.concurrent.TimeUnit

class IdentityGrpcTest : IntegrationTestBase() {
    @Autowired
    private lateinit var grpcServer: GrpcServer

    @Test
    fun `get user over grpc and reject unknown user`() {
        val channel = ManagedChannelBuilder.forAddress("127.0.0.1", grpcServer.port).usePlaintext().build()
        try {
            val stub = IdentityRpcGrpcKt.IdentityRpcCoroutineStub(channel)
            val admin =
                runBlocking {
                    stub.withDeadlineAfter(5, TimeUnit.SECONDS).getUser(
                        GetUserRequest.newBuilder().setUserId("a0000000-0000-0000-0000-000000000001").build(),
                    )
                }
            assertEquals("SYSTEM_ADMIN", admin.role)
            val error =
                assertThrows<StatusException> {
                    runBlocking {
                        stub.withDeadlineAfter(5, TimeUnit.SECONDS).getUser(
                            GetUserRequest.newBuilder().setUserId(UUID.randomUUID().toString()).build(),
                        )
                    }
                }
            assertEquals(Status.Code.NOT_FOUND, error.status.code)
        } finally {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS)
        }
    }
}
