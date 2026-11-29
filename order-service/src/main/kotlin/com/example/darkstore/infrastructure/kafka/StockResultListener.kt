package com.example.darkstore.infrastructure.kafka

import com.example.darkstore.application.services.ReservationResultService
import com.example.darkstore.contracts.events.STOCK_RESULTS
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
) {
    @KafkaListener(topics = [STOCK_RESULTS])
    fun onResult(payload: String) {
        results.applyResult(mapper.readValue(payload, StockReservationResult::class.java))
    }
}
