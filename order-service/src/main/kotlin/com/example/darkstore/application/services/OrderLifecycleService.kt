package com.example.darkstore.application.services

import com.example.darkstore.application.exceptions.EntityNotFoundException
import com.example.darkstore.contracts.events.StockAction
import com.example.darkstore.contracts.events.StockLifecycleCommand
import com.example.darkstore.contracts.events.StockLifecycleResult
import com.example.darkstore.dataAccess.models.OrderStatus
import com.example.darkstore.presentation.dto.objects.order.OrderResponse
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class OrderLifecycleService(
    private val jdbc: JdbcTemplate,
    private val mapper: ObjectMapper,
    private val orderService: OrderService,
) {
    @Transactional(rollbackFor = [Exception::class])
    fun changeStatus(
        id: UUID,
        target: OrderStatus,
        roles: Set<String>,
    ): OrderResponse {
        val manager = roles.any { it == "ROLE_MANAGER" || it == "ROLE_SYSTEM_ADMIN" }
        val allowed =
            when (target) {
                OrderStatus.PAID, OrderStatus.CANCELLED, OrderStatus.COMPLETED -> manager
                OrderStatus.ASSEMBLED -> manager || "ROLE_WAREHOUSE_STAFF" in roles
                OrderStatus.SHIPPED, OrderStatus.DELIVERED -> manager || "ROLE_COURIER" in roles
                else -> throw IllegalArgumentException("Unsupported status transition")
            }
        if (!allowed) throw AccessDeniedException("Role cannot change order to $target")
        val current = lockOrder(id)
        transition(id, current.status, target)
        return orderService.findById(id)
    }

    @Transactional(rollbackFor = [Exception::class])
    fun cancelOwn(
        id: UUID,
        userId: UUID?,
    ): OrderResponse {
        val current = lockOrder(id)
        if (userId == null || current.userId != userId) throw AccessDeniedException("Order does not belong to current user")
        transition(id, current.status, OrderStatus.CANCELLED)
        return orderService.findById(id)
    }

    private fun transition(
        id: UUID,
        current: OrderStatus,
        target: OrderStatus,
    ) {
        if (current == target) return
        when (target) {
            OrderStatus.CANCELLED, OrderStatus.ASSEMBLED -> {
                val action = if (target == OrderStatus.CANCELLED) StockAction.RELEASE else StockAction.CONSUME
                val pending = if (action == StockAction.RELEASE) OrderStatus.CANCEL_PENDING else OrderStatus.ASSEMBLY_PENDING
                if (current == pending) return
                check(current == OrderStatus.CREATED || current == OrderStatus.PAID) { "Cannot change $current to $target" }
                val command = StockLifecycleCommand(UUID.randomUUID(), id, action)
                jdbc.update(
                    """
                    UPDATE orders SET status = ?, previous_status = ?, pending_stock_command_id = ?,
                        rejection_reason = NULL, updated_at = now() WHERE id = ?
                    """.trimIndent(),
                    pending.name,
                    current.name,
                    command.eventId,
                    id,
                )
                jdbc.update(
                    "INSERT INTO outbox(id, aggregate_id, event_type, payload, created_at) VALUES (?, ?, ?, ?, NOW())",
                    command.eventId,
                    id,
                    "StockLifecycleRequested",
                    mapper.writeValueAsString(command),
                )
                return
            }
            OrderStatus.PAID -> check(current == OrderStatus.CREATED) { "Only CREATED orders can be paid" }
            OrderStatus.SHIPPED -> check(current == OrderStatus.ASSEMBLED) { "Only ASSEMBLED orders can be shipped" }
            OrderStatus.DELIVERED -> check(current == OrderStatus.SHIPPED) { "Only SHIPPED orders can be delivered" }
            OrderStatus.COMPLETED -> check(current == OrderStatus.DELIVERED) { "Only DELIVERED orders can be completed" }
            else -> throw IllegalArgumentException("Unsupported status transition")
        }
        jdbc.update("UPDATE orders SET status = ?, updated_at = now() WHERE id = ?", target.name, id)
    }

    @Transactional
    fun applyResult(result: StockLifecycleResult) {
        if (jdbc.update("INSERT INTO inbox(event_id) VALUES (?) ON CONFLICT DO NOTHING", result.eventId) == 0) return
        val pending = if (result.action == StockAction.RELEASE) "CANCEL_PENDING" else "ASSEMBLY_PENDING"
        val target = if (result.action == StockAction.RELEASE) "CANCELLED" else "ASSEMBLED"
        val updated =
            jdbc.update(
                """
                UPDATE orders SET status = CASE WHEN ? THEN ? ELSE previous_status END,
                    rejection_reason = ?, pending_stock_command_id = NULL, previous_status = NULL, updated_at = now()
                WHERE id = ? AND status = ? AND pending_stock_command_id = ?
                """.trimIndent(),
                result.success,
                target,
                result.reason,
                result.orderId,
                pending,
                result.commandId,
            )
        check(updated == 1) { "Stock lifecycle result does not match pending command" }
    }

    private fun lockOrder(id: UUID): LockedOrder =
        jdbc
            .query(
                "SELECT status, user_id FROM orders WHERE id = ? FOR UPDATE",
                { rs, _ -> LockedOrder(OrderStatus.valueOf(rs.getString("status")), rs.getObject("user_id", UUID::class.java)) },
                id,
            ).firstOrNull() ?: throw EntityNotFoundException("Order not found $id")

    private data class LockedOrder(
        val status: OrderStatus,
        val userId: UUID?,
    )
}
