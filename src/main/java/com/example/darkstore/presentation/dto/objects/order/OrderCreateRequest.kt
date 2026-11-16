package com.example.darkstore.presentation.dto.objects.order

import com.example.darkstore.dataAccess.models.PaymentType
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.NotNull

data class OrderCreateRequest(
    val customerName: String? = null,

    @field:NotBlank
    val customerPhone: String,

    val comment: String? = null,

    val paymentType: PaymentType,

    @field:Valid
    val address: DeliveryAddressDto,

    @field:NotEmpty
    @field:Valid
    val items: List<OrderItemCreateRequest>,
)
