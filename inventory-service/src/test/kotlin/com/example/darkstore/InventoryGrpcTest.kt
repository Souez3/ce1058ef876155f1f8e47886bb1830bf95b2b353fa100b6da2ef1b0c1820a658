package com.example.darkstore

import com.example.darkstore.contracts.inventory.GetProductsRequest
import com.example.darkstore.contracts.inventory.InventoryRpcGrpcKt
import com.example.darkstore.contracts.security.InternalGrpcAuth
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

class InventoryGrpcTest : IntegrationTestBase() {
    @Autowired
    private lateinit var grpcServer: GrpcServer

    @Test
    fun `missing and incorrect service credentials are rejected`() {
        for (token in listOf(null, "b".repeat(64))) {
            val builder = ManagedChannelBuilder.forAddress("127.0.0.1", grpcServer.port).usePlaintext()
            if (token != null) builder.intercept(InternalGrpcAuth.clientInterceptor(token))
            val channel = builder.build()
            try {
                val error =
                    assertThrows<StatusException> {
                        runBlocking {
                            InventoryRpcGrpcKt
                                .InventoryRpcCoroutineStub(channel)
                                .withDeadlineAfter(5, TimeUnit.SECONDS)
                                .getProducts(GetProductsRequest.newBuilder().addProductIds(UUID.randomUUID().toString()).build())
                        }
                    }
                assertEquals(Status.Code.UNAUTHENTICATED, error.status.code)
            } finally {
                channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS)
            }
        }
    }

    @Test
    fun `get product batch over grpc and reject unknown product`() {
        val first = createProduct(price = "100.25")
        val second = createProduct(price = "20.00")
        val channel =
            ManagedChannelBuilder
                .forAddress("127.0.0.1", grpcServer.port)
                .usePlaintext()
                .intercept(InternalGrpcAuth.clientInterceptor("a".repeat(64)))
                .build()
        try {
            val stub = InventoryRpcGrpcKt.InventoryRpcCoroutineStub(channel)
            val response =
                runBlocking {
                    stub.withDeadlineAfter(5, TimeUnit.SECONDS).getProducts(
                        GetProductsRequest.newBuilder().addAllProductIds(listOf(first.toString(), second.toString())).build(),
                    )
                }
            assertEquals(2, response.productsCount)
            assertEquals(listOf(first.toString(), second.toString()), response.productsList.map { it.productId })
            assertEquals(listOf("100.25", "20.00"), response.productsList.map { it.price })
            val error =
                assertThrows<StatusException> {
                    runBlocking {
                        stub.withDeadlineAfter(5, TimeUnit.SECONDS).getProducts(
                            GetProductsRequest
                                .newBuilder()
                                .addAllProductIds(listOf(first.toString(), UUID.randomUUID().toString()))
                                .build(),
                        )
                    }
                }
            assertEquals(Status.Code.NOT_FOUND, error.status.code)
            productService.deleteById(second)
            val deleted =
                assertThrows<StatusException> {
                    runBlocking {
                        stub.withDeadlineAfter(5, TimeUnit.SECONDS).getProducts(
                            GetProductsRequest.newBuilder().addProductIds(second.toString()).build(),
                        )
                    }
                }
            assertEquals(Status.Code.NOT_FOUND, deleted.status.code)
            val invalid =
                assertThrows<StatusException> {
                    runBlocking {
                        stub.withDeadlineAfter(5, TimeUnit.SECONDS).getProducts(
                            GetProductsRequest.newBuilder().addProductIds("invalid-id").build(),
                        )
                    }
                }
            assertEquals(Status.Code.INVALID_ARGUMENT, invalid.status.code)
        } finally {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS)
        }
    }
}
