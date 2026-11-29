package com.example.darkstore.presentation.controllers

import com.example.darkstore.application.services.CreateOrderUseCase
import com.example.darkstore.application.services.EditOrderUseCase
import com.example.darkstore.application.services.OrderLifecycleService
import com.example.darkstore.application.services.OrderService
import com.example.darkstore.dataAccess.models.OrderStatus
import com.example.darkstore.presentation.dto.mappers.toNewOrder
import com.example.darkstore.presentation.dto.objects.order.OrderCreateRequest
import com.example.darkstore.presentation.dto.objects.order.OrderItemsUpdateRequest
import com.example.darkstore.presentation.dto.objects.order.OrderResponse
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/api/v1/orders")
class OrderController(
    private val orderService: OrderService,
    private val createOrderUseCase: CreateOrderUseCase,
    private val lifecycle: OrderLifecycleService,
    private val editOrderUseCase: EditOrderUseCase,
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

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','MANAGER','WAREHOUSE_STAFF','COURIER')")
    fun updateStatus(
        @PathVariable id: UUID,
        @RequestParam status: OrderStatus,
        authentication: Authentication,
    ): ResponseEntity<OrderResponse> {
        val result = lifecycle.changeStatus(id, status, authentication.authorities.map { it.authority }.toSet())
        return if (result.status == OrderStatus.CANCEL_PENDING || result.status == OrderStatus.ASSEMBLY_PENDING) {
            ResponseEntity.accepted().body(result)
        } else {
            ResponseEntity.ok(result)
        }
    }

    @PatchMapping("/my/{id}/cancel")
    @PreAuthorize("isAuthenticated()")
    fun cancelMyOrder(
        @PathVariable id: UUID,
        authentication: Authentication,
    ): ResponseEntity<OrderResponse> {
        val result = lifecycle.cancelOwn(id, authentication.principal as? UUID)
        return if (result.status == OrderStatus.CANCEL_PENDING) ResponseEntity.accepted().body(result) else ResponseEntity.ok(result)
    }

    @PutMapping("/{id}/items")
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','MANAGER','WAREHOUSE_STAFF')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    suspend fun updateItems(
        @PathVariable id: UUID,
        @Valid @RequestBody request: OrderItemsUpdateRequest,
    ): OrderResponse = editOrderUseCase.edit(id, request)
}
