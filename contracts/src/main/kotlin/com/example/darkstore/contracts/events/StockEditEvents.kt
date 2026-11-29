package com.example.darkstore.contracts.events

import java.util.UUID

data class StockEditCommand(
    val eventId: UUID,
    val orderId: UUID,
    val targetItems: List<ReservationItem>,
)

data class StockEditResult(
    val eventId: UUID,
    val orderId: UUID,
    val commandId: UUID,
    val editAccepted: Boolean,
    val reason: String?,
)
