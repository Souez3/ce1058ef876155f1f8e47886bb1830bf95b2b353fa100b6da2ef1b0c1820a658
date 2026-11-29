package com.example.darkstore.application.services

import com.example.darkstore.contracts.events.StockReservationResult
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ReservationResultService(
    private val jdbc: JdbcTemplate,
) {
    @Transactional
    fun applyResult(result: StockReservationResult) {
        if (jdbc.update("INSERT INTO inbox(event_id) VALUES (?) ON CONFLICT DO NOTHING", result.eventId) == 0) return
        val commandExists =
            jdbc.queryForObject(
                "SELECT count(*) FROM outbox WHERE id = ? AND aggregate_id = ? AND event_type = 'ReserveStockRequested'",
                Long::class.java,
                result.commandId,
                result.orderId,
            ) == 1L
        check(commandExists) { "Reservation result does not match an order command" }
        val updated =
            jdbc.update(
                "UPDATE orders SET status = ?, rejection_reason = ?, updated_at = now() WHERE id = ? AND status = 'PENDING'",
                if (result.reserved) "CREATED" else "REJECTED",
                result.reason,
                result.orderId,
            )
        check(updated == 1) { "Order is not awaiting a reservation result: ${result.orderId}" }
    }
}
