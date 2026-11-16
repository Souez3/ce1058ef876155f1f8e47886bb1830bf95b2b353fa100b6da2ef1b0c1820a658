package com.example.darkstore.dataAccess.models

import jakarta.persistence.CascadeType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.OneToMany
import jakarta.persistence.Table

// Не data class: toString по умолчанию не печатает поля, passwordHash не утечёт в логи.
@Entity
@Table(name = "users")
class User(
    @Column(nullable = false)
    var firstName: String,

    var lastName: String?,

    @Column(unique = true)
    var email: String?,

    @Column(unique = true, nullable = false)
    val phone: String,

    @Column(name = "password_hash", nullable = false)
    var passwordHash: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var role: RoleEnum,
) : BaseEntity() {
    @OneToMany(mappedBy = "user", cascade = [CascadeType.ALL], orphanRemoval = true)
    var addresses: MutableList<DeliveryAddress> = mutableListOf()
}
