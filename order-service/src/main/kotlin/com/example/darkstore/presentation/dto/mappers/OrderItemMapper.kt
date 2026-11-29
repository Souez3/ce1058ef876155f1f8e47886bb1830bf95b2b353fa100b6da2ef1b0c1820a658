package com.example.darkstore.presentation.dto.mappers

import com.example.darkstore.dataAccess.models.OrderItem
import com.example.darkstore.presentation.dto.objects.order.OrderItemResponse

fun OrderItem.toResponse(): OrderItemResponse =
    OrderItemResponse(
        id = id,
        productId = productId,
        productName = productName,
        quantity = quantity,
        priceAtPurchase = priceAtPurchase,
    )
