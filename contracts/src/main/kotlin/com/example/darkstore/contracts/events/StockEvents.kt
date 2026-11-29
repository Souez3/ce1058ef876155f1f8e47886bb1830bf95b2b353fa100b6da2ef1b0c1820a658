package com.example.darkstore.contracts.events

import java.util.UUID

const val STOCK_COMMANDS = "darkstore.stock.commands.v1"
const val STOCK_RESULTS = "darkstore.stock.results.v1"

data class ReservationItem(
    val productId: UUID,
    val quantity: Int,
)

data class ReserveStockRequested(
    val eventId: UUID,
    val orderId: UUID,
    val items: List<ReservationItem>,
)

data class StockReservationResult(
    val eventId: UUID,
    val orderId: UUID,
    val commandId: UUID,
    val reserved: Boolean,
    val reason: String?,
)
