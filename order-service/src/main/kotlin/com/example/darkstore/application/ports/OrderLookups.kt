package com.example.darkstore.application.ports

import java.math.BigDecimal
import java.util.UUID

data class UserData(
    val id: UUID,
    val phone: String,
)

data class ProductData(
    val id: UUID,
    val name: String,
    val price: BigDecimal,
)

interface OrderLookups {
    suspend fun getUser(id: UUID): UserData

    suspend fun getProducts(ids: Collection<UUID>): Map<UUID, ProductData>
}
