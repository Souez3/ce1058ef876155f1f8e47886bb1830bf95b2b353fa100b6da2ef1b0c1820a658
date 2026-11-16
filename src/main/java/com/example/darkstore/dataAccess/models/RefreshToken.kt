package com.example.darkstore.dataAccess.models

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.time.Instant

@Entity
@Table(name = "refresh_token")
class RefreshToken(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    val user: User,

    @Column(nullable = false, unique = true, length = 128)
    val token: String,

    @Column(nullable = false)
    val expiresAt: Instant,
) : BaseEntity() {
    @Column(nullable = false)
    var revoked: Boolean = false

    val isActive: Boolean
        get() = !revoked && expiresAt.isAfter(Instant.now())
}




