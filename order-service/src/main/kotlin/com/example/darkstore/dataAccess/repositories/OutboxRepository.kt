package com.example.darkstore.dataAccess.repositories

import com.example.darkstore.dataAccess.models.OutboxEvent
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface OutboxRepository : JpaRepository<OutboxEvent, UUID>
