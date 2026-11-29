package com.example.darkstore.dataAccess.models

import java.math.BigDecimal

data class CartItem(
    val product: Product,
    val quantity: Int,
    val price: BigDecimal,
) {
    val totalPrice: BigDecimal
        get() = price.multiply(BigDecimal.valueOf(quantity.toLong()))
}
