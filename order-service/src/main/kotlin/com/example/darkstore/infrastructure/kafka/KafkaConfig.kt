package com.example.darkstore.infrastructure.kafka

import com.example.darkstore.contracts.events.STOCK_COMMANDS
import com.example.darkstore.contracts.events.STOCK_RESULTS
import com.fasterxml.jackson.core.JsonProcessingException
import org.apache.kafka.clients.admin.NewTopic
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.dao.TransientDataAccessException
import org.springframework.kafka.config.TopicBuilder
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer
import org.springframework.kafka.listener.DefaultErrorHandler
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.transaction.CannotCreateTransactionException
import org.springframework.util.backoff.FixedBackOff
import java.sql.SQLException

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = ["app.kafka.enabled"], havingValue = "true", matchIfMissing = true)
class KafkaConfig {
    @Bean
    fun stockCommands(): NewTopic =
        TopicBuilder
            .name(STOCK_COMMANDS)
            .partitions(1)
            .replicas(1)
            .build()

    @Bean
    fun stockResults(): NewTopic =
        TopicBuilder
            .name(STOCK_RESULTS)
            .partitions(1)
            .replicas(1)
            .build()

    @Bean
    fun stockCommandsDlt(): NewTopic = deadLetterTopic(STOCK_COMMANDS)

    @Bean
    fun stockResultsDlt(): NewTopic = deadLetterTopic(STOCK_RESULTS)

    private fun deadLetterTopic(topic: String): NewTopic =
        TopicBuilder
            .name("$topic.DLT")
            .partitions(1)
            .replicas(1)
            .config("retention.ms", "-1")
            .build()

    @Bean
    fun kafkaErrorHandler(kafka: KafkaTemplate<String, String>): DefaultErrorHandler {
        val recoverer =
            DeadLetterPublishingRecoverer(kafka).apply {
                setFailIfSendResultIsError(true)
            }
        return DefaultErrorHandler(recoverer, FixedBackOff(2000L, 2L)).apply {
            addNotRetryableExceptions(JsonProcessingException::class.java)
            setBackOffFunction { _, ex -> kafkaRetryBackOff(ex) }
        }
    }
}

internal fun kafkaRetryBackOff(error: Throwable): FixedBackOff {
    val transient =
        generateSequence(error) { it.cause }.any {
            it is CannotCreateTransactionException ||
                it is DataAccessResourceFailureException ||
                it is TransientDataAccessException ||
                (it is SQLException && it.sqlState?.startsWith("08") == true)
        }
    return FixedBackOff(2000L, if (transient) FixedBackOff.UNLIMITED_ATTEMPTS else 2L)
}
