package com.example.darkstore.dataAccess.models

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Table

@Entity
@Table(name = "delivery_addresses")
class DeliveryAddress(
    @Column(nullable = false)
    val street: String,
    @Column(nullable = false)
    val house: String,
    val apartment: String? = null,
    @Column(nullable = false)
    val city: String,
    val entrance: String? = null,
    val floor: String? = null,
) : BaseEntity()
