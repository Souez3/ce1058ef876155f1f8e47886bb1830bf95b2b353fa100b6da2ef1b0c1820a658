package com.example.darkstore.presentation.dto.objects.stock

import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.PositiveOrZero
import java.math.BigDecimal

data class StockAddRequest(
    @field:Positive
    val quantity: Int,

    @field:PositiveOrZero
    val purchasePrice: BigDecimal? = null,
)
