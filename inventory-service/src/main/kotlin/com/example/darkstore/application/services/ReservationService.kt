package com.example.darkstore.application.services

import com.example.darkstore.contracts.events.ReserveStockRequested
import com.example.darkstore.contracts.events.StockReservationResult
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class ReservationService(
    private val jdbc: JdbcTemplate,
    private val mapper: ObjectMapper,
) {
    @Transactional(rollbackFor = [Exception::class])
    fun reserve(command: ReserveStockRequested) {
        if (jdbc.update("INSERT INTO inbox(event_id) VALUES (?) ON CONFLICT DO NOTHING", command.eventId) == 0) return
        val quantities = command.items.groupBy { it.productId }.mapValues { (_, items) -> items.sumOf { it.quantity.toLong() } }
        val valid =
            command.items.size in 1..500 &&
                command.items.all { it.quantity > 0 } &&
                quantities.values.all { it <= Int.MAX_VALUE }
        // Serialize commands for the same order even if a different event ID is delivered.
        val inserted =
            jdbc.update(
                "INSERT INTO stock_reservation(order_id, command_id, status) VALUES (?, ?, 'REJECTED') ON CONFLICT DO NOTHING",
                command.orderId,
                command.eventId,
            )
        check(inserted == 1) { "Unexpected second reservation command for order ${command.orderId}" }
        val reason = if (valid) checkAvailability(quantities) else "Invalid reservation items"
        if (reason == null) {
            quantities.toSortedMap().forEach { (productId, quantity) ->
                check(
                    jdbc.update(
                        "UPDATE stock SET reserved_quantity = reserved_quantity + ?, " +
                            "version = version + 1, updated_at = now() WHERE product_id = ?",
                        quantity.toInt(),
                        productId,
                    ) == 1,
                )
                jdbc.update(
                    "INSERT INTO stock_reservation_item(order_id, product_id, quantity) VALUES (?, ?, ?)",
                    command.orderId,
                    productId,
                    quantity.toInt(),
                )
            }
        }
        jdbc.update(
            "UPDATE stock_reservation SET status = ?, reason = ? WHERE order_id = ?",
            if (reason == null) "RESERVED" else "REJECTED",
            reason,
            command.orderId,
        )
        val result = StockReservationResult(UUID.randomUUID(), command.orderId, command.eventId, reason == null, reason)
        jdbc.update(
            "INSERT INTO outbox(id, aggregate_id, event_type, payload) VALUES (?, ?, ?, ?)",
            result.eventId,
            result.orderId,
            if (result.reserved) "StockReserved" else "StockRejected",
            mapper.writeValueAsString(result),
        )
    }

    private fun checkAvailability(quantities: Map<UUID, Long>): String? {
        // Lock rows in a consistent order; validate the whole batch before changing any stock.
        for ((id, quantity) in quantities.toSortedMap()) {
            val available =
                jdbc
                    .query(
                        """
                        SELECT s.quantity - s.reserved_quantity AS available
                        FROM stock s JOIN products p ON p.id = s.product_id
                        WHERE s.product_id = ? AND p.removed = false
                        FOR UPDATE OF s, p
                        """.trimIndent(),
                        { rs, _ -> rs.getInt("available") },
                        id,
                    ).firstOrNull()
            if (available == null || available.toLong() < quantity) return "Insufficient stock for product $id"
        }
        return null
    }
}
