package com.example.darkstore.application.services

import com.example.darkstore.application.ports.OrderLookups
import com.example.darkstore.common.PhoneNormalizer
import com.example.darkstore.dataAccess.models.NewOrder
import com.example.darkstore.dataAccess.models.PaymentType
import com.example.darkstore.presentation.dto.objects.order.OrderResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class CreateOrderUseCase(
    private val lookups: OrderLookups,
    private val persistence: OrderPersistence,
) {
    suspend fun create(
        request: NewOrder,
        userId: UUID?,
    ): OrderResponse =
        coroutineScope {
            require(request.items.size in 1..500) { "Order must have 1 to 500 items" }
            require(request.items.all { it.quantity > 0 }) { "Quantity must be positive" }
            require(userId != null || request.paymentType != PaymentType.CASH) {
                "Cash payment is available only for authenticated users"
            }
            val phone = PhoneNormalizer.normalize(request.customerPhone)
            val user = userId?.let { id -> async { lookups.getUser(id) } }
            val products = async { lookups.getProducts(request.items.map { it.productId }.distinct()) }
            val verifiedUser = user?.await()
            if (verifiedUser != null && verifiedUser.id != userId) throw AccessDeniedException("Invalid user identity")
            require(request.paymentType != PaymentType.CASH || verifiedUser?.phone == phone) {
                "Cash payment is available only for the account's own phone number"
            }
            val catalog = products.await()
            withContext(Dispatchers.IO) {
                persistence.savePending(request.copy(customerPhone = phone), userId, catalog)
            }
        }
}
