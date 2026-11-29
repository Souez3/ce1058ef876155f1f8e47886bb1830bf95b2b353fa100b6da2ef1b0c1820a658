package com.example.darkstore.infrastructure.kafka

import com.example.darkstore.application.services.ReservationService
import com.example.darkstore.contracts.events.ReserveStockRequested
import com.example.darkstore.contracts.events.STOCK_COMMANDS
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component

@Component
@ConditionalOnProperty(name = ["app.kafka.enabled"], havingValue = "true", matchIfMissing = true)
class StockCommandListener(
    private val mapper: ObjectMapper,
    private val reservations: ReservationService,
) {
    @KafkaListener(topics = [STOCK_COMMANDS])
    fun onCommand(payload: String) {
        reservations.reserve(mapper.readValue(payload, ReserveStockRequested::class.java))
    }
}
