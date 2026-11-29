package com.example.darkstore.dataAccess.models

import jakarta.persistence.CascadeType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.OneToMany
import jakarta.persistence.OneToOne
import jakarta.persistence.Table
import java.math.BigDecimal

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
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    val user: User?,
) : BaseEntity() {
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: OrderStatus = OrderStatus.CREATED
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
        product: Product,
        quantity: Int,
    ): OrderItem {
        val item =
            OrderItem(
                order = this,
                product = product,
                quantity = quantity,
                priceAtPurchase = product.price,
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
