package com.example.darkstore.dataAccess.models

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "outbox")
class OutboxEvent(
    @Id
    val id: UUID,
    @Column(nullable = false)
    val aggregateId: UUID,
    @Column(nullable = false, length = 100)
    val eventType: String,
    @Column(nullable = false, columnDefinition = "text")
    val payload: String,
    @Column(nullable = false)
    val createdAt: Instant = Instant.now(),
    var publishedAt: Instant? = null,
    @Column(nullable = false)
    var attempts: Int = 0,
)
