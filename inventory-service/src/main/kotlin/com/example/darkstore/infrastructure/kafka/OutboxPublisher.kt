package com.example.darkstore.infrastructure.kafka

import com.example.darkstore.contracts.events.STOCK_RESULTS
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.util.UUID
import java.util.concurrent.TimeUnit

@Component
@ConditionalOnProperty(name = ["app.kafka.enabled"], havingValue = "true", matchIfMissing = true)
class OutboxPublisher(
    private val jdbc: JdbcTemplate,
    private val kafka: KafkaTemplate<String, String>,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelay = 500)
    @Transactional
    fun publishNext() {
        val event =
            jdbc
                .query(
                    """
                    SELECT id, aggregate_id, payload FROM outbox WHERE published_at IS NULL
                    ORDER BY created_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
                    """.trimIndent(),
                ) { rs, _ ->
                    Pending(
                        rs.getObject("id", UUID::class.java),
                        rs.getString("aggregate_id"),
                        rs.getString("payload"),
                    )
                }.firstOrNull() ?: return

        jdbc.update("UPDATE outbox SET attempts = attempts + 1 WHERE id = ?", event.id)

        try {
            kafka.send(STOCK_RESULTS, event.key, event.payload).get(5, TimeUnit.SECONDS)
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw ex
        } catch (ex: Exception) {
            log.warn("Outbox event {} was not acknowledged; will retry", event.id, ex)
            return
        }
        jdbc.update("UPDATE outbox SET published_at = now() WHERE id = ?", event.id)
    }

    private data class Pending(
        val id: UUID,
        val key: String,
        val payload: String,
    )
}
