package com.example.darkstore.infrastructure.kafka

import com.example.darkstore.contracts.events.STOCK_COMMANDS
import com.example.darkstore.contracts.events.STOCK_RESULTS
import org.apache.kafka.clients.admin.NewTopic
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.kafka.config.TopicBuilder
import org.springframework.kafka.listener.DefaultErrorHandler
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.util.backoff.FixedBackOff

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
    fun kafkaErrorHandler(): DefaultErrorHandler =
        DefaultErrorHandler(FixedBackOff(2000L, FixedBackOff.UNLIMITED_ATTEMPTS)).apply {
            setClassifications(emptyMap(), true)
        }
}
