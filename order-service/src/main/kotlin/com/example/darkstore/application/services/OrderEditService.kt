package com.example.darkstore.application.services

import com.example.darkstore.application.exceptions.EntityNotFoundException
import com.example.darkstore.application.ports.ProductData
import com.example.darkstore.contracts.events.ReservationItem
import com.example.darkstore.contracts.events.StockEditCommand
import com.example.darkstore.contracts.events.StockEditResult
import com.example.darkstore.dataAccess.models.OrderStatus
import com.example.darkstore.presentation.dto.objects.order.OrderItemResponse
import com.example.darkstore.presentation.dto.objects.order.OrderItemUpdateRequest
import com.example.darkstore.presentation.dto.objects.order.OrderResponse
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.util.UUID

@Service
class OrderEditService(
    private val jdbc: JdbcTemplate,
    private val mapper: ObjectMapper,
    private val orders: OrderService,
) {
    @Transactional(rollbackFor = [Exception::class])
    fun stage(
        id: UUID,
        changes: List<OrderItemUpdateRequest>,
        catalog: Map<UUID, ProductData>,
    ): OrderResponse {
        val status =
            jdbc
                .query(
                    "SELECT status FROM orders WHERE id = ? FOR UPDATE",
                    { rs, _ -> OrderStatus.valueOf(rs.getString("status")) },
                    id,
                ).firstOrNull() ?: throw EntityNotFoundException("Order not found $id")
        check(status == OrderStatus.CREATED || status == OrderStatus.PAID) { "Cannot edit order in $status" }
        val current = orders.findById(id)
        val items = current.items.toMutableList()
        require(changes.size in 1..500) { "Edit must contain 1 to 500 changes" }
        for (change in changes) {
            val index =
                change.orderItemId?.let { itemId ->
                    items.indexOfFirst { it.id == itemId }.also {
                        if (it < 0) throw EntityNotFoundException("Order item not found: $itemId")
                    }
                }
            if (change.remove) {
                items.removeAt(requireNotNull(index) { "orderItemId is required" })
                continue
            }
            require(change.quantity > 0) { "Quantity must be positive" }
            val productId = requireNotNull(change.productId) { "productId is required" }
            val product = catalog[productId] ?: throw EntityNotFoundException("Product not found: $productId")
            val old = index?.let { items[it] }
            val next =
                if (old != null && old.productId == productId) {
                    old.copy(quantity = change.quantity)
                } else {
                    OrderItemResponse(old?.id ?: UUID.randomUUID(), product.id, product.name, change.quantity, product.price)
                }
            if (index == null) items.add(next) else items[index] = next
        }
        require(items.size in 1..500) { "Order must contain 1 to 500 items" }
        val total = items.fold(BigDecimal.ZERO) { acc, item -> acc + item.priceAtPurchase * item.quantity.toBigDecimal() }
        require(total <= BigDecimal("99999999.99")) { "Order total exceeds supported limit" }
        val quantities = items.groupBy { it.productId }.mapValues { (_, lines) -> lines.sumOf { it.quantity.toLong() } }
        require(quantities.values.all { it in 1L..Int.MAX_VALUE.toLong() }) { "Quantity exceeds supported limit" }
        val command =
            StockEditCommand(
                UUID.randomUUID(),
                id,
                quantities.map { (product, quantity) -> ReservationItem(product, quantity.toInt()) },
            )
        jdbc.update(
            "INSERT INTO pending_order_edit(order_id, command_id, items, total_price) VALUES (?, ?, ?, ?)",
            id,
            command.eventId,
            mapper.writeValueAsString(items),
            total,
        )
        jdbc.update(
            """
            UPDATE orders SET status = 'EDIT_PENDING', previous_status = ?, pending_stock_command_id = ?,
                rejection_reason = NULL, updated_at = now() WHERE id = ?
            """.trimIndent(),
            status.name,
            command.eventId,
            id,
        )
        jdbc.update(
            "INSERT INTO outbox(id, aggregate_id, event_type, payload, created_at) VALUES (?, ?, ?, ?, now())",
            command.eventId,
            id,
            "StockEditRequested",
            mapper.writeValueAsString(command),
        )
        return current.copy(status = OrderStatus.EDIT_PENDING)
    }

    @Transactional(rollbackFor = [Exception::class])
    fun applyResult(result: StockEditResult) {
        if (jdbc.update("INSERT INTO inbox(event_id) VALUES (?) ON CONFLICT DO NOTHING", result.eventId) == 0) return
        val locked =
            jdbc
                .query(
                    "SELECT pending_stock_command_id FROM orders WHERE id = ? AND status = 'EDIT_PENDING' FOR UPDATE",
                    { rs, _ -> rs.getObject(1, UUID::class.java) },
                    result.orderId,
                ).firstOrNull()
        check(locked == result.commandId) { "Edit result does not match pending command" }
        val edit =
            jdbc
                .query(
                    "SELECT items, total_price FROM pending_order_edit WHERE order_id = ? AND command_id = ?",
                    { rs, _ -> PendingEdit(rs.getString("items"), rs.getBigDecimal("total_price")) },
                    result.orderId,
                    result.commandId,
                ).single()
        if (result.editAccepted) {
            val items = mapper.readValue(edit.items, Array<OrderItemResponse>::class.java).toList()
            val targetIds = items.map { requireNotNull(it.id) }.toSet()
            val existing =
                jdbc.query(
                    "SELECT id FROM order_items WHERE order_id = ?",
                    { rs, _ -> rs.getObject(1, UUID::class.java) },
                    result.orderId,
                )
            for (id in existing.filterNot { it in targetIds }) {
                jdbc.update("DELETE FROM order_items WHERE id = ? AND order_id = ?", id, result.orderId)
            }
            for (item in items) {
                val updated =
                    jdbc.update(
                        """
                        INSERT INTO order_items(id, order_id, product_id, product_name, quantity, price_at_purchase,
                            removed, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, false, now(), now())
                        ON CONFLICT (id) DO UPDATE SET product_id = EXCLUDED.product_id, product_name = EXCLUDED.product_name,
                            quantity = EXCLUDED.quantity, price_at_purchase = EXCLUDED.price_at_purchase, updated_at = now()
                        WHERE order_items.order_id = EXCLUDED.order_id
                        """.trimIndent(),
                        item.id,
                        result.orderId,
                        item.productId,
                        item.productName,
                        item.quantity,
                        item.priceAtPurchase,
                    )
                check(updated == 1) { "Order item does not belong to order" }
            }
            jdbc.update("UPDATE orders SET total_price = ? WHERE id = ?", edit.total, result.orderId)
        }
        jdbc.update(
            """
            UPDATE orders SET status = previous_status, previous_status = NULL, pending_stock_command_id = NULL,
                rejection_reason = ?, updated_at = now() WHERE id = ?
            """.trimIndent(),
            result.reason,
            result.orderId,
        )
        jdbc.update("DELETE FROM pending_order_edit WHERE order_id = ?", result.orderId)
    }

    private data class PendingEdit(
        val items: String,
        val total: BigDecimal,
    )
}
