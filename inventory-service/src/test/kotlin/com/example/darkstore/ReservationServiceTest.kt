package com.example.darkstore

import com.example.darkstore.application.services.ReservationService
import com.example.darkstore.contracts.events.ReservationItem
import com.example.darkstore.contracts.events.ReserveStockRequested
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

class ReservationServiceTest : IntegrationTestBase() {
    @Autowired private lateinit var reservations: ReservationService

    @Autowired private lateinit var jdbc: JdbcTemplate

    @Test
    fun `duplicate message reserves only once`() {
        val id = createProduct(quantity = 5)
        val command = ReserveStockRequested(UUID.randomUUID(), UUID.randomUUID(), listOf(ReservationItem(id, 2)))
        reservations.reserve(command)
        reservations.reserve(command)
        assertEquals(2, stockOf(id).reservedQuantity)
        assertEquals(1L, jdbc.queryForObject("SELECT count(*) FROM outbox WHERE aggregate_id = ?", Long::class.java, command.orderId))
    }

    @Test
    fun `insufficient stock rejects the entire batch and persists result`() {
        val first = createProduct(quantity = 5)
        val second = createProduct(quantity = 1)
        val command =
            ReserveStockRequested(
                UUID.randomUUID(),
                UUID.randomUUID(),
                listOf(ReservationItem(first, 2), ReservationItem(second, 2)),
            )
        reservations.reserve(command)
        assertEquals(0, stockOf(first).reservedQuantity)
        assertEquals(0, stockOf(second).reservedQuantity)
        assertEquals(
            "StockRejected",
            jdbc.queryForObject("SELECT event_type FROM outbox WHERE aggregate_id = ?", String::class.java, command.orderId),
        )
    }
}
