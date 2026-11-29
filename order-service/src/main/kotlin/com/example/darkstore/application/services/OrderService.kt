package com.example.darkstore.application.services

import com.example.darkstore.application.exceptions.EntityNotFoundException
import com.example.darkstore.common.PhoneNormalizer
import com.example.darkstore.dataAccess.models.OrderStatus
import com.example.darkstore.dataAccess.repositories.OrderRepository
import com.example.darkstore.presentation.dto.mappers.toResponse
import com.example.darkstore.presentation.dto.objects.order.OrderResponse
import org.springframework.data.repository.findByIdOrNull
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class OrderService(
    private val orders: OrderRepository,
) {
    fun findById(id: UUID): OrderResponse =
        orders.findByIdOrNull(id)?.toResponse()
            ?: throw EntityNotFoundException("Order not found $id")

    fun findAll(): List<OrderResponse> = orders.findAll().map { it.toResponse() }

    fun findMyOrders(userId: UUID?): List<OrderResponse> {
        if (userId == null) throw AccessDeniedException("Not authenticated")
        return orders.findByUserIdOrderByCreatedAtDesc(userId).map { it.toResponse() }
    }

    fun findByPhone(phone: String): List<OrderResponse> =
        orders.findByCustomerPhone(PhoneNormalizer.normalize(phone)).map { it.toResponse() }

    fun findByStatus(status: OrderStatus): List<OrderResponse> = orders.findByStatus(status).map { it.toResponse() }
}
