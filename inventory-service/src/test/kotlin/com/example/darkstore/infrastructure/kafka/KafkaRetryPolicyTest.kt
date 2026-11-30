package com.example.darkstore.infrastructure.kafka

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.transaction.CannotCreateTransactionException
import org.springframework.util.backoff.FixedBackOff
import java.sql.SQLException

class KafkaRetryPolicyTest {
    @Test
    fun `unexpected failures have two retries`() {
        val backOff = kafkaRetryBackOff(IllegalStateException("Unexpected result"))
        assertEquals(2L, backOff.maxAttempts)
    }

    @Test
    fun `database resource failure keeps retrying`() {
        val error = IllegalStateException("Listener failed", DataAccessResourceFailureException("Unavailable"))
        assertEquals(FixedBackOff.UNLIMITED_ATTEMPTS, kafkaRetryBackOff(error).maxAttempts)
    }

    @Test
    fun `transaction startup failure keeps retrying`() {
        val error = CannotCreateTransactionException("Unavailable")
        assertEquals(FixedBackOff.UNLIMITED_ATTEMPTS, kafkaRetryBackOff(error).maxAttempts)
    }

    @Test
    fun `connection SQL state keeps retrying`() {
        val error = SQLException("Connection lost", "08006")
        assertEquals(FixedBackOff.UNLIMITED_ATTEMPTS, kafkaRetryBackOff(error).maxAttempts)
    }
}
