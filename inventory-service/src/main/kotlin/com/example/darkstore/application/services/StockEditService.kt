package com.example.darkstore.application.services

import com.example.darkstore.contracts.events.StockEditCommand
import com.example.darkstore.contracts.events.StockEditResult
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class StockEditService(
    private val jdbc: JdbcTemplate,
    private val mapper: ObjectMapper,
) {
    @Transactional(rollbackFor = [Exception::class])
    fun apply(command: StockEditCommand) {
        if (jdbc.update("INSERT INTO inbox(event_id) VALUES (?) ON CONFLICT DO NOTHING", command.eventId) == 0) return
        val status =
            jdbc
                .query(
                    "SELECT status FROM stock_reservation WHERE order_id = ? FOR UPDATE",
                    { rs, _ -> rs.getString(1) },
                    command.orderId,
                ).firstOrNull()
        val target = command.targetItems.groupBy { it.productId }.mapValues { (_, items) -> items.sumOf { it.quantity.toLong() } }
        val valid =
            command.targetItems.size in 1..500 &&
                command.targetItems.all { it.quantity > 0 } &&
                target.values.all { it in 1L..Int.MAX_VALUE.toLong() }
        val reason =
            when {
                status != "RESERVED" -> "Order has no active reservation"
                !valid -> "Invalid reservation items"
                else -> adjust(command.orderId, target.mapValues { it.value.toInt() })
            }
        val result = StockEditResult(UUID.randomUUID(), command.orderId, command.eventId, reason == null, reason)
        jdbc.update(
            "INSERT INTO outbox(id, aggregate_id, event_type, payload, created_at) VALUES (?, ?, ?, ?, now())",
            result.eventId,
            result.orderId,
            "StockEditResult",
            mapper.writeValueAsString(result),
        )
    }

    private fun adjust(
        orderId: UUID,
        target: Map<UUID, Int>,
    ): String? {
        val current =
            jdbc
                .query(
                    "SELECT product_id, quantity FROM stock_reservation_item WHERE order_id = ?",
                    { rs, _ -> rs.getObject(1, UUID::class.java) to rs.getInt(2) },
                    orderId,
                ).toMap()
        check(current.isNotEmpty()) { "Active reservation has no items" }
        val ids = (current.keys + target.keys).sorted()
        // Lock and check all rows before modifying any of them.
        for (id in ids) {
            val old = current[id] ?: 0
            val delta = (target[id] ?: 0) - old
            val stock =
                jdbc
                    .query(
                        """
                        SELECT s.quantity, s.reserved_quantity, p.removed FROM stock s JOIN products p ON p.id = s.product_id
                        WHERE s.product_id = ? FOR UPDATE OF s, p
                        """.trimIndent(),
                        { rs, _ -> StockRow(rs.getInt(1), rs.getInt(2), rs.getBoolean(3)) },
                        id,
                    ).firstOrNull()
            if (stock == null) {
                check(old == 0) { "Reserved product has no stock" }
                return "Product not found: $id"
            }
            check(stock.reserved >= old && stock.quantity >= stock.reserved) { "Stock invariant violated for $id" }
            if (delta > 0 && (stock.removed || stock.quantity - stock.reserved < delta)) return "Insufficient stock for product $id"
        }
        for (id in ids) {
            val delta = (target[id] ?: 0) - (current[id] ?: 0)
            if (delta != 0) {
                check(
                    jdbc.update(
                        "UPDATE stock SET reserved_quantity = reserved_quantity + ?, " +
                            "version = version + 1, updated_at = now() WHERE product_id = ?",
                        delta,
                        id,
                    ) == 1,
                )
            }
        }
        jdbc.update("DELETE FROM stock_reservation_item WHERE order_id = ?", orderId)
        for ((id, quantity) in target) {
            jdbc.update("INSERT INTO stock_reservation_item(order_id, product_id, quantity) VALUES (?, ?, ?)", orderId, id, quantity)
        }
        return null
    }

    private data class StockRow(
        val quantity: Int,
        val reserved: Int,
        val removed: Boolean,
    )
}
