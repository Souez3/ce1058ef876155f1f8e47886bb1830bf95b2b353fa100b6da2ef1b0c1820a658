package com.example.darkstore.dataAccess.models

import java.util.UUID

data class NewOrder(
    val customerName: String?,
    val customerPhone: String,
    val comment: String?,
    val paymentType: PaymentType,
    val address: DeliveryAddress,
    val items: List<NewOrderItem>,
)

data class NewOrderItem(
    val productId: UUID,
    val quantity: Int,
)
