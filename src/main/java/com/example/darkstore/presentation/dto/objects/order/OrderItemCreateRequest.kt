package com.example.darkstore.presentation.dto.objects.order

import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Positive
import java.util.UUID

data class OrderItemCreateRequest(
    val productId: UUID,

    @field:Positive
    val quantity: Int,
)
