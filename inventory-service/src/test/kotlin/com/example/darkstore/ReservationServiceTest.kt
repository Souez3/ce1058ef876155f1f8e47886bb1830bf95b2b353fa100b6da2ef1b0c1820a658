package com.example.darkstore

import com.example.darkstore.application.services.ReservationService
import com.example.darkstore.application.services.StockEditService
import com.example.darkstore.application.services.StockLifecycleService
import com.example.darkstore.contracts.events.ReservationItem
import com.example.darkstore.contracts.events.ReserveStockRequested
import com.example.darkstore.contracts.events.StockAction
import com.example.darkstore.contracts.events.StockEditCommand
import com.example.darkstore.contracts.events.StockLifecycleCommand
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

    @Autowired private lateinit var lifecycle: StockLifecycleService

    @Test
    fun `release preserves physical stock and is idempotent`() {
        val id = createProduct(quantity = 5)
        val command = ReserveStockRequested(UUID.randomUUID(), UUID.randomUUID(), listOf(ReservationItem(id, 2)))
        reservations.reserve(command)
        val release = StockLifecycleCommand(UUID.randomUUID(), command.orderId, StockAction.RELEASE)
        lifecycle.apply(release)
        lifecycle.apply(release)
        assertEquals(5, stockOf(id).quantity)
        assertEquals(0, stockOf(id).reservedQuantity)
    }

    @Test
    fun `consume deducts physical stock exactly once`() {
        val id = createProduct(quantity = 5)
        val command = ReserveStockRequested(UUID.randomUUID(), UUID.randomUUID(), listOf(ReservationItem(id, 2)))
        reservations.reserve(command)
        val consume = StockLifecycleCommand(UUID.randomUUID(), command.orderId, StockAction.CONSUME)
        lifecycle.apply(consume)
        lifecycle.apply(consume)
        assertEquals(3, stockOf(id).quantity)
        assertEquals(0, stockOf(id).reservedQuantity)
    }

    @Autowired private lateinit var edits: StockEditService

    @Test
    fun `edit replaces reservation atomically and ignores duplicate messages`() {
        val first = createProduct(quantity = 5)
        val second = createProduct(quantity = 4)
        val initial = ReserveStockRequested(UUID.randomUUID(), UUID.randomUUID(), listOf(ReservationItem(first, 2)))
        reservations.reserve(initial)
        val command = StockEditCommand(UUID.randomUUID(), initial.orderId, listOf(ReservationItem(second, 3)))
        edits.apply(command)
        edits.apply(command)
        assertEquals(0, stockOf(first).reservedQuantity)
        assertEquals(3, stockOf(second).reservedQuantity)
        lifecycle.apply(StockLifecycleCommand(UUID.randomUUID(), initial.orderId, StockAction.CONSUME))
        assertEquals(5, stockOf(first).quantity)
        assertEquals(1, stockOf(second).quantity)
        assertEquals(0, stockOf(second).reservedQuantity)
    }

    @Test
    fun `insufficient stock leaves previous reservation intact`() {
        val first = createProduct(quantity = 5)
        val second = createProduct(quantity = 1)
        val initial = ReserveStockRequested(UUID.randomUUID(), UUID.randomUUID(), listOf(ReservationItem(first, 2)))
        reservations.reserve(initial)
        val command = StockEditCommand(UUID.randomUUID(), initial.orderId, listOf(ReservationItem(second, 3)))
        edits.apply(command)
        assertEquals(2, stockOf(first).reservedQuantity)
        assertEquals(0, stockOf(second).reservedQuantity)
        lifecycle.apply(StockLifecycleCommand(UUID.randomUUID(), initial.orderId, StockAction.RELEASE))
        assertEquals(0, stockOf(first).reservedQuantity)
    }
}
