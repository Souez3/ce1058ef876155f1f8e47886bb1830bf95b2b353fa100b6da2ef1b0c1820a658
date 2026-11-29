package com.example.darkstore.presentation.dto.mappers

import com.example.darkstore.dataAccess.models.OrderItem
import com.example.darkstore.presentation.dto.objects.order.OrderItemResponse

fun OrderItem.toResponse(): OrderItemResponse =
    OrderItemResponse(
        id = id,
        productId = requireNotNull(product.id) { "Product is not persisted" },
        productName = product.name,
        quantity = quantity,
        priceAtPurchase = priceAtPurchase,
    )
