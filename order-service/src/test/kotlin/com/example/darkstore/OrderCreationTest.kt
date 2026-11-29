package com.example.darkstore

import com.example.darkstore.application.exceptions.EntityNotFoundException
import com.example.darkstore.application.ports.OrderLookups
import com.example.darkstore.application.ports.ProductData
import com.example.darkstore.application.ports.UserData
import com.example.darkstore.application.services.CreateOrderUseCase
import com.example.darkstore.application.services.OrderEditService
import com.example.darkstore.application.services.OrderLifecycleService
import com.example.darkstore.application.services.OrderPersistence
import com.example.darkstore.application.services.OrderService
import com.example.darkstore.application.services.ReservationResultService
import com.example.darkstore.contracts.events.StockAction
import com.example.darkstore.contracts.events.StockEditResult
import com.example.darkstore.contracts.events.StockLifecycleResult
import com.example.darkstore.contracts.events.StockReservationResult
import com.example.darkstore.dataAccess.models.DeliveryAddress
import com.example.darkstore.dataAccess.models.NewOrder
import com.example.darkstore.dataAccess.models.NewOrderItem
import com.example.darkstore.dataAccess.models.OrderStatus
import com.example.darkstore.dataAccess.models.PaymentType
import com.example.darkstore.dataAccess.repositories.OrderRepository
import com.example.darkstore.dataAccess.repositories.OutboxRepository
import com.example.darkstore.presentation.dto.objects.order.OrderItemUpdateRequest
import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.containers.PostgreSQLContainer
import java.math.BigDecimal
import java.util.UUID

@SpringBootTest
@ActiveProfiles("test")
class OrderCreationTest {
    @Autowired private lateinit var persistence: OrderPersistence

    @Autowired private lateinit var orders: OrderRepository

    @Autowired private lateinit var outbox: OutboxRepository

    @Autowired private lateinit var mapper: ObjectMapper

    @Autowired private lateinit var transaction: TransactionTemplate

    companion object {
        @JvmField
        @field:ServiceConnection
        val postgres: PostgreSQLContainer<*> =
            PostgreSQLContainer<Nothing>("postgres:16-alpine").apply {
                start()
                Runtime.getRuntime().addShutdownHook(Thread { stop() })
            }
    }

    private val productId = UUID.randomUUID()
    private val userId = UUID.randomUUID()
    private val phone = "+79123456789"
    private val product = ProductData(productId, "Milk", BigDecimal("99.90"))
    private val catalog = mapOf(productId to product)

    private fun request(paymentType: PaymentType = PaymentType.CARD) =
        NewOrder(
            customerName = "Test",
            customerPhone = phone,
            comment = null,
            paymentType = paymentType,
            address = DeliveryAddress(street = "Street", house = "1", city = "City"),
            items = listOf(NewOrderItem(productId, 2)),
        )

    @Test
    fun `order and outbox are committed with product snapshot`() {
        val result = persistence.savePending(request(), null, catalog)
        assertEquals(OrderStatus.PENDING, result.status)
        assertEquals(BigDecimal("199.80"), result.totalPrice)
        assertEquals("Milk", result.items.single().productName)
        assertTrue(orders.existsById(result.id))
        val event = outbox.findAll().single { it.aggregateId == result.id }
        assertEquals("ReserveStockRequested", event.eventType)
        assertEquals(result.id.toString(), mapper.readTree(event.payload)["orderId"].asText())
        assertEquals(event.id.toString(), mapper.readTree(event.payload)["eventId"].asText())
    }

    @Test
    fun `rolling back transaction removes order and outbox together`() {
        val beforeOrders = orders.count()
        val beforeEvents = outbox.count()
        transaction.executeWithoutResult { status ->
            persistence.savePending(request(), null, catalog)
            outbox.flush()
            status.setRollbackOnly()
        }
        assertEquals(beforeOrders, orders.count())
        assertEquals(beforeEvents, outbox.count())
    }

    @Test
    fun `remote product failure creates neither order nor event`() {
        val beforeOrders = orders.count()
        val beforeEvents = outbox.count()
        val lookups =
            object : OrderLookups {
                override suspend fun getUser(id: UUID) = UserData(id, phone)

                override suspend fun getProducts(ids: Collection<UUID>): Map<UUID, ProductData> =
                    throw EntityNotFoundException("Product not found")
            }
        assertThrows<EntityNotFoundException> {
            runBlocking { CreateOrderUseCase(lookups, persistence).create(request(), null) }
        }
        assertEquals(beforeOrders, orders.count())
        assertEquals(beforeEvents, outbox.count())
    }

    @Test
    fun `independent lookups run concurrently before saving`() {
        val userStarted = CompletableDeferred<Unit>()
        val productsStarted = CompletableDeferred<Unit>()
        val lookups =
            object : OrderLookups {
                override suspend fun getUser(id: UUID): UserData {
                    userStarted.complete(Unit)
                    productsStarted.await()
                    return UserData(id, phone)
                }

                override suspend fun getProducts(ids: Collection<UUID>): Map<UUID, ProductData> {
                    productsStarted.complete(Unit)
                    userStarted.await()
                    return catalog
                }
            }
        val result =
            runBlocking {
                withTimeout(5_000) { CreateOrderUseCase(lookups, persistence).create(request(PaymentType.CASH), userId) }
            }
        assertEquals(userId, result.userId)
        assertEquals(OrderStatus.PENDING, result.status)
    }

    @Autowired private lateinit var reservationResults: ReservationResultService

    @Test
    fun `reservation success is applied once`() {
        val order = persistence.savePending(request(), null, catalog)
        val command = outbox.findAll().single { it.aggregateId == order.id }
        val result = StockReservationResult(UUID.randomUUID(), order.id, command.id, true, null)
        reservationResults.applyResult(result)
        reservationResults.applyResult(result)
        assertEquals(OrderStatus.CREATED, orders.findById(order.id).orElseThrow().status)
    }

    @Test
    fun `reservation rejection changes pending order status`() {
        val order = persistence.savePending(request(), null, catalog)
        val command = outbox.findAll().single { it.aggregateId == order.id }
        val result = StockReservationResult(UUID.randomUUID(), order.id, command.id, false, "Insufficient stock")
        reservationResults.applyResult(result)
        assertEquals(OrderStatus.REJECTED, orders.findById(order.id).orElseThrow().status)
    }

    @Autowired private lateinit var lifecycle: OrderLifecycleService

    @Test
    fun `assembly waits for inventory and blocks premature shipping`() {
        val order = persistence.savePending(request(), userId, catalog)
        val reserve = outbox.findAll().single { it.aggregateId == order.id }
        reservationResults.applyResult(StockReservationResult(UUID.randomUUID(), order.id, reserve.id, true, null))
        val roles = setOf("ROLE_MANAGER")
        assertEquals(OrderStatus.ASSEMBLY_PENDING, lifecycle.changeStatus(order.id, OrderStatus.ASSEMBLED, roles).status)
        assertThrows<IllegalStateException> { lifecycle.changeStatus(order.id, OrderStatus.SHIPPED, roles) }
        val command = outbox.findAll().single { it.aggregateId == order.id && it.eventType == "StockLifecycleRequested" }
        val result = StockLifecycleResult(UUID.randomUUID(), order.id, command.id, StockAction.CONSUME, true, null)
        lifecycle.applyResult(result)
        lifecycle.applyResult(result)
        assertEquals(OrderStatus.ASSEMBLED, orders.findById(order.id).orElseThrow().status)
        assertEquals(OrderStatus.SHIPPED, lifecycle.changeStatus(order.id, OrderStatus.SHIPPED, roles).status)
    }

    @Test
    fun `owner cancellation is asynchronous and rejected result restores previous status`() {
        val order = persistence.savePending(request(), userId, catalog)
        val reserve = outbox.findAll().single { it.aggregateId == order.id }
        reservationResults.applyResult(StockReservationResult(UUID.randomUUID(), order.id, reserve.id, true, null))
        assertThrows<org.springframework.security.access.AccessDeniedException> { lifecycle.cancelOwn(order.id, UUID.randomUUID()) }
        assertEquals(OrderStatus.CANCEL_PENDING, lifecycle.cancelOwn(order.id, userId).status)
        assertEquals(OrderStatus.CANCEL_PENDING, lifecycle.cancelOwn(order.id, userId).status)
        val command = outbox.findAll().single { it.aggregateId == order.id && it.eventType == "StockLifecycleRequested" }
        val result = StockLifecycleResult(UUID.randomUUID(), order.id, command.id, StockAction.RELEASE, false, "No reservation")
        lifecycle.applyResult(result)
        assertEquals(OrderStatus.CREATED, orders.findById(order.id).orElseThrow().status)
        assertEquals(OrderStatus.CANCEL_PENDING, lifecycle.cancelOwn(order.id, userId).status)
        val retry =
            outbox.findAll().single {
                it.aggregateId == order.id && it.eventType == "StockLifecycleRequested" && it.id != command.id
            }
        lifecycle.applyResult(StockLifecycleResult(UUID.randomUUID(), order.id, retry.id, StockAction.RELEASE, true, null))
        assertEquals(OrderStatus.CANCELLED, orders.findById(order.id).orElseThrow().status)
    }

    @Autowired private lateinit var edits: OrderEditService

    @Autowired private lateinit var orderQueries: OrderService

    @Test
    fun `edit waits for stock and preserves original price`() {
        val order = persistence.savePending(request(), userId, catalog)
        val reserve = outbox.findAll().single { it.aggregateId == order.id }
        reservationResults.applyResult(StockReservationResult(UUID.randomUUID(), order.id, reserve.id, true, null))
        val change = OrderItemUpdateRequest(order.items.single().id, productId, 3)
        val newCatalog = mapOf(productId to product.copy(price = BigDecimal("150.00")))
        val pending = edits.stage(order.id, listOf(change), newCatalog)
        assertEquals(OrderStatus.EDIT_PENDING, pending.status)
        assertEquals(2, pending.items.single().quantity)
        assertThrows<IllegalStateException> { lifecycle.changeStatus(order.id, OrderStatus.ASSEMBLED, setOf("ROLE_MANAGER")) }
        val command = outbox.findAll().single { it.aggregateId == order.id && it.eventType == "StockEditRequested" }
        val result = StockEditResult(UUID.randomUUID(), order.id, command.id, true, null)
        edits.applyResult(result)
        edits.applyResult(result)
        val edited = orderQueries.findById(order.id)
        assertEquals(OrderStatus.CREATED, edited.status)
        assertEquals(order.items.single().id, edited.items.single().id)
        assertEquals(3, edited.items.single().quantity)
        assertEquals(BigDecimal("299.70"), edited.totalPrice)
    }

    @Test
    fun `rejected edit leaves order items unchanged`() {
        val order = persistence.savePending(request(), userId, catalog)
        val reserve = outbox.findAll().single { it.aggregateId == order.id }
        reservationResults.applyResult(StockReservationResult(UUID.randomUUID(), order.id, reserve.id, true, null))
        val change = OrderItemUpdateRequest(order.items.single().id, productId, 10)
        edits.stage(order.id, listOf(change), catalog)
        val command = outbox.findAll().single { it.aggregateId == order.id && it.eventType == "StockEditRequested" }
        edits.applyResult(StockEditResult(UUID.randomUUID(), order.id, command.id, false, "Insufficient stock"))
        val restored = orderQueries.findById(order.id)
        assertEquals(OrderStatus.CREATED, restored.status)
        assertEquals(order.items, restored.items)
        assertEquals(order.totalPrice, restored.totalPrice)
    }
}
