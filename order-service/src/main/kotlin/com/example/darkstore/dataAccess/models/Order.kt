package com.example.darkstore.dataAccess.models

import jakarta.persistence.CascadeType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.JoinColumn
import jakarta.persistence.OneToMany
import jakarta.persistence.OneToOne
import jakarta.persistence.Table
import java.math.BigDecimal
import java.util.UUID

@Entity
@Table(name = "orders")
class Order(
    val customerName: String?, // TODO: без дэфолтов, ЗАКРЫТО
    @Column(nullable = false)
    val customerPhone: String, // TODO: убрать вары, ЗАКРЫТО
    @OneToOne(cascade = [CascadeType.ALL])
    @JoinColumn(nullable = false)
    val address: DeliveryAddress, // TODO: lateinit не дружит со мпрингом, ЗАКРЫТО
    val comment: String?,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var paymentType: PaymentType,
    // null для гостевых заказов
    @Column(name = "user_id")
    val userId: UUID?,
) : BaseEntity() {
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: OrderStatus = OrderStatus.PENDING
        protected set

    @OneToMany(mappedBy = "order", cascade = [CascadeType.ALL], orphanRemoval = true)
    val items: MutableList<OrderItem> = mutableListOf()

    @Column(nullable = false, precision = 10, scale = 2)
    var totalPrice: BigDecimal = BigDecimal.ZERO
        protected set

    fun changeStatus(newStatus: OrderStatus) {
        status = newStatus
    }

    fun addItem(
        productId: UUID,
        productName: String,
        price: BigDecimal,
        quantity: Int,
    ): OrderItem {
        val item =
            OrderItem(
                order = this,
                productId = productId,
                productName = productName,
                quantity = quantity,
                priceAtPurchase = price,
            )
        items.add(item)
        recalculateTotal()
        return item
    }

    fun removeItem(item: OrderItem) {
        items.remove(item)
        recalculateTotal()
    }

    fun recalculateTotal() {
        totalPrice =
            items.fold(BigDecimal.ZERO) { acc, i ->
                acc + i.priceAtPurchase * BigDecimal.valueOf(i.quantity.toLong())
            }
    }
}
