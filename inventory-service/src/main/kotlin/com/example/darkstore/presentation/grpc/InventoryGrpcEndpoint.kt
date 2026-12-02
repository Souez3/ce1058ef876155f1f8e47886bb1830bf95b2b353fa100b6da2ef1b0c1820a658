package com.example.darkstore.presentation.grpc

import com.example.darkstore.application.exceptions.EntityNotFoundException
import com.example.darkstore.application.services.ProductService
import com.example.darkstore.contracts.inventory.GetProductsRequest
import com.example.darkstore.contracts.inventory.GetProductsResponse
import com.example.darkstore.contracts.inventory.InventoryRpcGrpcKt
import com.example.darkstore.contracts.inventory.ProductSnapshot
import io.grpc.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class InventoryGrpcEndpoint(
    private val productService: ProductService,
) : InventoryRpcGrpcKt.InventoryRpcCoroutineImplBase() {
    override suspend fun getProducts(request: GetProductsRequest): GetProductsResponse =
        withContext(Dispatchers.IO) {
            if (request.productIdsCount !in 1..500) {
                throw Status.INVALID_ARGUMENT.withDescription("Expected 1 to 500 product IDs").asRuntimeException()
            }

            val ids =
                try {
                    request.productIdsList.map(UUID::fromString).distinct()
                } catch (_: IllegalArgumentException) {
                    throw Status.INVALID_ARGUMENT.withDescription("Invalid product ID").asRuntimeException()
                }

            val products =
                try {
                    productService.findAllByIds(ids).map { product ->
                        ProductSnapshot
                            .newBuilder()
                            .setProductId(requireNotNull(product.id).toString())
                            .setName(product.name)
                            .setPrice(product.price.toPlainString())
                            .build()
                    }
                } catch (_: EntityNotFoundException) {
                    throw Status.NOT_FOUND.withDescription("Product not found").asRuntimeException()
                }

            GetProductsResponse.newBuilder().addAllProducts(products).build()
        }
}
