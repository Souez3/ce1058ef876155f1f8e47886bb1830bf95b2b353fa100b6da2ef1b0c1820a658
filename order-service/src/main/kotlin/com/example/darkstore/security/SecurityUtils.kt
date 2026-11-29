package com.example.darkstore.security

import org.springframework.security.core.context.SecurityContextHolder
import java.util.UUID

object SecurityUtils {
    @JvmStatic
    fun getCurrentUserId(): UUID? = SecurityContextHolder.getContext().authentication?.principal as? UUID
}
