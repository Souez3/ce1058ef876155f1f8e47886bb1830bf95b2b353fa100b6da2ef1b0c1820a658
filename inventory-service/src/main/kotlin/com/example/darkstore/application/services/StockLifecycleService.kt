package com.example.darkstore.application.services

import com.example.darkstore.contracts.events.StockAction
import com.example.darkstore.contracts.events.StockLifecycleCommand
import com.example.darkstore.contracts.events.StockLifecycleResult
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class StockLifecycleService(
    private val jdbc: JdbcTemplate,
    private val mapper: ObjectMapper,
) {
    @Transactional(rollbackFor = [Exception::class])
    fun apply(command: StockLifecycleCommand) {
        if (jdbc.update("INSERT INTO inbox(event_id) VALUES (?) ON CONFLICT DO NOTHING", command.eventId) == 0) return
        val status =
            jdbc
                .query(
                    "SELECT status FROM stock_reservation WHERE order_id = ? FOR UPDATE",
                    { rs, _ -> rs.getString("status") },
                    command.orderId,
                ).firstOrNull()

        val reason = if (status == "RESERVED") null else "Order has no active reservation"

        if (reason == null) {
            val items =
                jdbc.query(
                    "SELECT product_id, quantity FROM stock_reservation_item WHERE order_id = ? ORDER BY product_id",
                    { rs, _ -> Item(rs.getObject("product_id", UUID::class.java), rs.getInt("quantity")) },
                    command.orderId,
                )

            check(items.isNotEmpty()) { "Active reservation has no items" }

            for (item in items.sortedBy { it.id }) {
                val deduction = if (command.action == StockAction.CONSUME) item.quantity else 0

                val updated =
                    jdbc.update(
                        """
                        UPDATE stock SET quantity = quantity - ?, reserved_quantity = reserved_quantity - ?,
                            version = version + 1, updated_at = now()
                        WHERE product_id = ? AND reserved_quantity >= ? AND quantity >= ?
                        """.trimIndent(),
                        deduction,
                        item.quantity,
                        item.id,
                        item.quantity,
                        deduction,
                    )

                check(updated == 1) { "Stock invariant violated for ${item.id}" }
            }
            jdbc.update(
                "UPDATE stock_reservation SET status = ? WHERE order_id = ?",
                if (command.action == StockAction.CONSUME) "CONSUMED" else "RELEASED",
                command.orderId,
            )
        }

        val result =
            StockLifecycleResult(
                UUID.randomUUID(),
                command.orderId,
                command.eventId,
                command.action,
                reason == null,
                reason,
            )
        jdbc.update(
            "INSERT INTO outbox(id, aggregate_id, event_type, payload) VALUES (?, ?, ?, ?)",
            result.eventId,
            result.orderId,
            "StockLifecycleResult",
            mapper.writeValueAsString(result),
        )
    }

    private data class Item(
        val id: UUID,
        val quantity: Int,
    )
}
