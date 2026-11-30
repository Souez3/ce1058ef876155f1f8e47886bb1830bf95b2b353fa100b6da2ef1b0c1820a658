package com.example.darkstore.dataAccess.grpc

import com.example.darkstore.application.exceptions.EntityNotFoundException
import com.example.darkstore.application.exceptions.RemoteServiceException
import com.example.darkstore.application.ports.OrderLookups
import com.example.darkstore.application.ports.ProductData
import com.example.darkstore.application.ports.UserData
import com.example.darkstore.contracts.identity.GetUserRequest
import com.example.darkstore.contracts.identity.IdentityRpcGrpcKt
import com.example.darkstore.contracts.inventory.GetProductsRequest
import com.example.darkstore.contracts.inventory.InventoryRpcGrpcKt
import com.example.darkstore.contracts.security.InternalGrpcAuth
import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import jakarta.annotation.PreDestroy
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Component
import java.util.UUID
import java.util.concurrent.TimeUnit

@Component
class GrpcOrderLookups(
    @Value("\${app.remote.identity-host}") identityHost: String,
    @Value("\${app.remote.identity-port}") identityPort: Int,
    @Value("\${app.remote.inventory-host}") inventoryHost: String,
    @Value("\${app.remote.inventory-port}") inventoryPort: Int,
    @param:Value("\${app.remote.deadline-ms}") private val deadlineMs: Long,
    @param:Value("\${app.internal-grpc-token}") private val internalToken: String,
) : OrderLookups {
    private val identityChannel = channel(identityHost, identityPort)
    private val inventoryChannel = channel(inventoryHost, inventoryPort)
    private val identity = IdentityRpcGrpcKt.IdentityRpcCoroutineStub(identityChannel)
    private val inventory = InventoryRpcGrpcKt.InventoryRpcCoroutineStub(inventoryChannel)

    override suspend fun getUser(id: UUID): UserData =
        remote("Identity", true) {
            val response =
                identity
                    .withDeadlineAfter(deadlineMs, TimeUnit.MILLISECONDS)
                    .getUser(GetUserRequest.newBuilder().setUserId(id.toString()).build())
            UserData(UUID.fromString(response.userId), response.phone)
        }

    override suspend fun getProducts(ids: Collection<UUID>): Map<UUID, ProductData> =
        remote("Inventory", false) {
            val request = GetProductsRequest.newBuilder().addAllProductIds(ids.map(UUID::toString)).build()
            val response = inventory.withDeadlineAfter(deadlineMs, TimeUnit.MILLISECONDS).getProducts(request)
            response.productsList.associate { product ->
                val id = UUID.fromString(product.productId)
                id to ProductData(id, product.name, product.price.toBigDecimal())
            }
        }

    private suspend fun <T> remote(
        service: String,
        userLookup: Boolean,
        call: suspend () -> T,
    ): T =
        try {
            retryGrpcRead(call)
        } catch (ex: StatusException) {
            throw mapError(service, userLookup, ex)
        } catch (ex: StatusRuntimeException) {
            throw mapError(service, userLookup, ex)
        }

    private fun mapError(
        service: String,
        userLookup: Boolean,
        cause: Throwable,
    ): RuntimeException =
        when (Status.fromThrowable(cause).code) {
            Status.Code.NOT_FOUND ->
                if (userLookup) AccessDeniedException("User not found") else EntityNotFoundException("Product not found")
            Status.Code.INVALID_ARGUMENT -> IllegalArgumentException("Invalid lookup request")
            Status.Code.DEADLINE_EXCEEDED -> RemoteServiceException(HttpStatus.GATEWAY_TIMEOUT, "$service timed out", cause)
            Status.Code.UNAVAILABLE -> RemoteServiceException(HttpStatus.SERVICE_UNAVAILABLE, "$service unavailable", cause)
            else -> RemoteServiceException(HttpStatus.BAD_GATEWAY, "$service request failed", cause)
        }

    private fun channel(
        host: String,
        port: Int,
    ): ManagedChannel =
        ManagedChannelBuilder
            .forAddress(host, port)
            .usePlaintext()
            .intercept(InternalGrpcAuth.clientInterceptor(internalToken))
            .build()

    @PreDestroy
    fun close() {
        val channels = listOf(identityChannel, inventoryChannel)
        channels.forEach { it.shutdown() }
        try {
            channels.forEach { if (!it.awaitTermination(5, TimeUnit.SECONDS)) it.shutdownNow() }
        } catch (_: InterruptedException) {
            channels.forEach { it.shutdownNow() }
            Thread.currentThread().interrupt()
        }
    }
}
