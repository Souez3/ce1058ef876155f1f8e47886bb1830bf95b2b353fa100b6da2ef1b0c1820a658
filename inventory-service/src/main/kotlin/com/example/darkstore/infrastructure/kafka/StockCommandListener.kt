package com.example.darkstore.infrastructure.kafka

import com.example.darkstore.application.services.ReservationService
import com.example.darkstore.application.services.StockEditService
import com.example.darkstore.application.services.StockLifecycleService
import com.example.darkstore.contracts.events.ReserveStockRequested
import com.example.darkstore.contracts.events.STOCK_COMMANDS
import com.example.darkstore.contracts.events.StockEditCommand
import com.example.darkstore.contracts.events.StockLifecycleCommand
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component

@Component
@ConditionalOnProperty(name = ["app.kafka.enabled"], havingValue = "true", matchIfMissing = true)
class StockCommandListener(
    private val mapper: ObjectMapper,
    private val reservations: ReservationService,
    private val lifecycle: StockLifecycleService,
    private val edits: StockEditService,
) {
    @KafkaListener(topics = [STOCK_COMMANDS])
    fun onCommand(payload: String) {
        val node = mapper.readTree(payload)

        if (node.has("targetItems")) {
            edits.apply(mapper.treeToValue(node, StockEditCommand::class.java))
        } else if (node.has("action")) {
            lifecycle.apply(mapper.treeToValue(node, StockLifecycleCommand::class.java))
        } else {
            reservations.reserve(mapper.treeToValue(node, ReserveStockRequested::class.java))
        }
    }
}
