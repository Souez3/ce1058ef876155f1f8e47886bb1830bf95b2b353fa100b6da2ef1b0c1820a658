package com.example.darkstore.application.services

import com.example.darkstore.application.exceptions.EntityNotFoundException
import com.example.darkstore.application.ports.ProductData
import com.example.darkstore.contracts.events.ReservationItem
import com.example.darkstore.contracts.events.ReserveStockRequested
import com.example.darkstore.dataAccess.models.NewOrder
import com.example.darkstore.dataAccess.models.Order
import com.example.darkstore.dataAccess.models.OutboxEvent
import com.example.darkstore.dataAccess.repositories.OrderRepository
import com.example.darkstore.dataAccess.repositories.OutboxRepository
import com.example.darkstore.presentation.dto.mappers.toResponse
import com.example.darkstore.presentation.dto.objects.order.OrderResponse
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class OrderPersistence(
    private val orders: OrderRepository,
    private val outbox: OutboxRepository,
    private val mapper: ObjectMapper,
) {
    @Transactional(rollbackFor = [Exception::class])
    fun savePending(
        request: NewOrder,
        userId: UUID?,
        catalog: Map<UUID, ProductData>,
    ): OrderResponse {
        val order =
            Order(
                customerName = request.customerName,
                customerPhone = request.customerPhone,
                address = request.address,
                comment = request.comment,
                paymentType = request.paymentType,
                userId = userId,
            )
        request.items.forEach { item ->
            val product = catalog[item.productId] ?: throw EntityNotFoundException("Product not found: ${item.productId}")
            order.addItem(product.id, product.name, product.price, item.quantity)
        }
        val saved = orders.saveAndFlush(order)
        val orderId = requireNotNull(saved.id)
        val eventId = UUID.randomUUID()
        val payload =
            ReserveStockRequested(
                eventId,
                orderId,
                saved.items.map { ReservationItem(it.productId, it.quantity) },
            )
        outbox.save(OutboxEvent(eventId, orderId, "ReserveStockRequested", mapper.writeValueAsString(payload)))
        return saved.toResponse()
    }
}
