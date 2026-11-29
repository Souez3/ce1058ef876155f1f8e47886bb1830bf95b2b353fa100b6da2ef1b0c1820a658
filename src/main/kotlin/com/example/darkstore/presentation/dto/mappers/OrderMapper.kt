package com.example.darkstore.presentation.dto.mappers

import com.example.darkstore.dataAccess.models.NewOrder
import com.example.darkstore.dataAccess.models.NewOrderItem
import com.example.darkstore.dataAccess.models.Order
import com.example.darkstore.presentation.dto.objects.order.OrderCreateRequest
import com.example.darkstore.presentation.dto.objects.order.OrderResponse

fun OrderCreateRequest.toNewOrder(): NewOrder =
    NewOrder(
        customerName = customerName,
        customerPhone = customerPhone,
        comment = comment,
        paymentType = paymentType,
        address = address.toEntity(),
        items = items.map { NewOrderItem(productId = it.productId, quantity = it.quantity) },
    )

fun Order.toResponse(): OrderResponse =
    OrderResponse(
        id = requireNotNull(id) { "Order is not persisted" },
        customerName = customerName,
        customerPhone = customerPhone,
        status = status,
        address = address.toDto(),
        comment = comment,
        paymentType = paymentType,
        totalPrice = totalPrice,
        userId = user?.id,
        items = items.map { it.toResponse() },
    )
