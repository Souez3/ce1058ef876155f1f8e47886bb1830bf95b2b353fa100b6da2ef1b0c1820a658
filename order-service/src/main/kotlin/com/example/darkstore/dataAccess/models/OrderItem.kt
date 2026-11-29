package com.example.darkstore.dataAccess.models

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.math.BigDecimal
import java.util.UUID

@Entity
@Table(name = "order_items")
class OrderItem(
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(nullable = false)
    val order: Order,
    @Column(nullable = false)
    var productId: UUID,
    @Column(nullable = false)
    var productName: String,
    @Column(nullable = false)
    var quantity: Int,
    @Column(nullable = false, precision = 10, scale = 2)
    var priceAtPurchase: BigDecimal,
) : BaseEntity()
