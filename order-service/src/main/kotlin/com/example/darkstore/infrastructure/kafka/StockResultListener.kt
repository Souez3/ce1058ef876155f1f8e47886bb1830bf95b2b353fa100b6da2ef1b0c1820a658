package com.example.darkstore.infrastructure.kafka

import com.example.darkstore.application.services.OrderEditService
import com.example.darkstore.application.services.OrderLifecycleService
import com.example.darkstore.application.services.ReservationResultService
import com.example.darkstore.contracts.events.STOCK_RESULTS
import com.example.darkstore.contracts.events.StockEditResult
import com.example.darkstore.contracts.events.StockLifecycleResult
import com.example.darkstore.contracts.events.StockReservationResult
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component

@Component
@ConditionalOnProperty(name = ["app.kafka.enabled"], havingValue = "true", matchIfMissing = true)
class StockResultListener(
    private val mapper: ObjectMapper,
    private val results: ReservationResultService,
    private val lifecycle: OrderLifecycleService,
    private val edits: OrderEditService,
) {
    @KafkaListener(topics = [STOCK_RESULTS])
    fun onResult(payload: String) {
        val node = mapper.readTree(payload)
        if (node.has("editAccepted")) {
            edits.applyResult(mapper.treeToValue(node, StockEditResult::class.java))
        } else if (node.has("action")) {
            lifecycle.applyResult(mapper.treeToValue(node, StockLifecycleResult::class.java))
        } else {
            results.applyResult(mapper.treeToValue(node, StockReservationResult::class.java))
        }
    }
}
