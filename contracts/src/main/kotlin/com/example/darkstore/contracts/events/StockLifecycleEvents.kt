package com.example.darkstore.contracts.events

import java.util.UUID

enum class StockAction { RELEASE, CONSUME }

data class StockLifecycleCommand(
    val eventId: UUID,
    val orderId: UUID,
    val action: StockAction,
)

data class StockLifecycleResult(
    val eventId: UUID,
    val orderId: UUID,
    val commandId: UUID,
    val action: StockAction,
    val success: Boolean,
    val reason: String?,
)
