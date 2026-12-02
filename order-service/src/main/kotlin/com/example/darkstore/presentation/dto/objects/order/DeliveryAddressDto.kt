package com.example.darkstore.presentation.dto.objects.order

import jakarta.validation.constraints.NotBlank

data class DeliveryAddressDto(
    @field:NotBlank
    val city: String,
    @field:NotBlank
    val street: String,
    @field:NotBlank
    val house: String,
    val entrance: String? = null,
    val floor: String? = null,
    val apartment: String? = null,
    // value is accepted but not stored
    val intercom: String? = null,
)
