package com.example.darkstore

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class BatchReservationTest : IntegrationTestBase() {
    @Test
    fun `all items are reserved in one transaction`() {
        val first = createProduct(quantity = 5)
        val second = createProduct(quantity = 3)
        stockService.reserveItems(mapOf(first to 2, second to 3))
        assertEquals(2, stockOf(first).reservedQuantity)
        assertEquals(3, stockOf(second).reservedQuantity)
    }

    @Test
    fun `insufficient stock rolls back the entire batch`() {
        val ids = listOf(createProduct(quantity = 5), createProduct(quantity = 5)).sorted()
        assertThrows<IllegalArgumentException> {
            stockService.reserveItems(mapOf(ids[0] to 2, ids[1] to 6))
        }
        assertEquals(0, stockOf(ids[0]).reservedQuantity)
        assertEquals(0, stockOf(ids[1]).reservedQuantity)
    }
}
