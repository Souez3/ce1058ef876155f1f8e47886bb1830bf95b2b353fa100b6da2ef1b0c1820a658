package com.example.darkstore.presentation.controllers

import com.example.darkstore.application.services.CreateOrderUseCase
import com.example.darkstore.application.services.OrderService
import com.example.darkstore.dataAccess.models.OrderStatus
import com.example.darkstore.presentation.dto.mappers.toNewOrder
import com.example.darkstore.presentation.dto.objects.order.OrderCreateRequest
import com.example.darkstore.presentation.dto.objects.order.OrderResponse
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/api/v1/orders")
class OrderController(
    private val orderService: OrderService,
    private val createOrderUseCase: CreateOrderUseCase,
) {
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','MANAGER','WAREHOUSE_STAFF','COURIER') or @orderSecurity.isOwner(#id)")
    fun getById(
        @PathVariable id: UUID,
    ): OrderResponse = orderService.findById(id)

    @GetMapping
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','MANAGER','WAREHOUSE_STAFF')")
    fun getAll(): List<OrderResponse> = orderService.findAll()

    @GetMapping("/status/{status}")
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','MANAGER','WAREHOUSE_STAFF','COURIER')")
    fun getByStatus(
        @PathVariable status: OrderStatus,
    ): List<OrderResponse> = orderService.findByStatus(status)

    @GetMapping("/phone/{phone}")
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','MANAGER','WAREHOUSE_STAFF')")
    fun getByPhone(
        @PathVariable phone: String,
    ): List<OrderResponse> = orderService.findByPhone(phone)

    @GetMapping("/my")
    fun myOrders(authentication: Authentication?): List<OrderResponse> = orderService.findMyOrders(authentication?.principal as? UUID)

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    suspend fun create(
        @Valid @RequestBody request: OrderCreateRequest,
        authentication: Authentication?,
    ): OrderResponse = createOrderUseCase.create(request.toNewOrder(), authentication?.principal as? UUID)
}
