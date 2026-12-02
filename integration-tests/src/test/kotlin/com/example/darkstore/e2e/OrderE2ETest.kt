package com.example.darkstore.e2e

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.math.BigDecimal
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.time.Duration
import java.util.UUID
import java.util.concurrent.TimeUnit

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OrderE2ETest {
    private val baseUrl = (System.getenv("E2E_BASE_URL") ?: "http://localhost:8080").trimEnd('/')
    private val phone = System.getenv("E2E_PHONE") ?: "+70000000001"
    private val password = System.getenv("E2E_PASSWORD") ?: "admin123"
    private val product = UUID.fromString("cccccccc-1111-1111-1111-111111111111")
    private val secondProduct = UUID.fromString("eeeeeeee-1111-1111-1111-111111111111")
    private val mapper = ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
    private val http =
        HttpClient
            .newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build()
    private lateinit var token: String
    private lateinit var userId: String
    private lateinit var price: BigDecimal

    @BeforeAll
    fun login() {
        val auth = request("POST", "/auth/login", setOf(200), mapOf("phone" to phone, "password" to password), authenticated = false)
        token = auth["accessToken"].asText()
        userId = auth["userId"].asText()
        price = request("GET", "/products/$product", setOf(200))["price"].decimalValue()
    }

    @Test
    fun `successful order lifecycle`() {
        val before = stock(product)
        assertTrue(before.available >= 2, "Need at least two available demo units")

        val id = createOrder("E2E-${UUID.randomUUID()}", product to 2)
        val order = waitStatus(id, "CREATED")
        assertEquals(0, price.multiply(BigDecimal.valueOf(2)).compareTo(order["totalPrice"].decimalValue()))
        assertEquals("RESERVED", reservation(id))
        assertEquals(before.copy(reserved = before.reserved + 2), stock(product))

        request("PATCH", "/orders/$id/status?status=ASSEMBLED", setOf(202))
        waitStatus(id, "ASSEMBLED")
        assertEquals("CONSUMED", reservation(id))
        assertEquals(before.copy(quantity = before.quantity - 2), stock(product))

        for (status in listOf("SHIPPED", "DELIVERED", "COMPLETED")) {
            val updated = request("PATCH", "/orders/$id/status?status=$status", setOf(200))
            assertEquals(status, updated["status"].asText())
        }
    }

    @Test
    fun `insufficient stock rejects whole reservation`() {
        val before = stock(product)
        val secondBefore = stock(secondProduct)
        assertTrue(before.available >= 1, "Need at least one available demo unit")

        val id = createOrder("E2E-${UUID.randomUUID()}", product to 1, secondProduct to (secondBefore.available + 1))
        waitStatus(id, "REJECTED")
        assertEquals("REJECTED", reservation(id))
        assertEquals(before, stock(product))
        assertEquals(secondBefore, stock(secondProduct))
    }

    @Test
    fun `unavailable inventory does not create order`() {
        val name = "E2E-${UUID.randomUUID()}"
        try {
            compose("stop", "inventory-service")
            request("POST", "/orders", setOf(503, 504), payload(name, product to 1))
            assertEquals("0", sql("order_db", "SELECT count(*) FROM orders WHERE customer_name = '$name'"))
        } finally {
            compose("up", "-d", "--wait", "inventory-service")
        }
    }

    private fun createOrder(
        name: String,
        vararg items: Pair<UUID, Int>,
    ): UUID {
        val order = request("POST", "/orders", setOf(202), payload(name, *items))
        assertEquals("PENDING", order["status"].asText())
        assertEquals(userId, order["userId"].asText())
        return UUID.fromString(order["id"].asText())
    }

    private fun payload(
        name: String,
        vararg items: Pair<UUID, Int>,
    ): Map<String, Any> =
        mapOf(
            "customerName" to name,
            "customerPhone" to phone,
            "paymentType" to "CARD",
            "address" to mapOf("city" to "Novosibirsk", "street" to "Test", "house" to "1"),
            "items" to items.map { (id, quantity) -> mapOf("productId" to id.toString(), "quantity" to quantity) },
        )

    private fun waitStatus(
        id: UUID,
        expected: String,
    ): JsonNode {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90)
        while (true) {
            val order = request("GET", "/orders/$id", setOf(200))
            val actual = order["status"].asText()
            if (actual == expected) return order
            check(System.nanoTime() < deadline) { "$id: expected $expected, got $actual" }
            Thread.sleep(1_000)
        }
    }

    private fun request(
        method: String,
        path: String,
        expected: Set<Int>,
        body: Any? = null,
        authenticated: Boolean = true,
    ): JsonNode {
        val builder =
            HttpRequest
                .newBuilder(URI.create("$baseUrl/api/v1$path"))
                .timeout(Duration.ofSeconds(40))
                .header("Accept", "application/json")
        if (authenticated) builder.header("Authorization", "Bearer $token")
        val publisher =
            if (body == null) {
                HttpRequest.BodyPublishers.noBody()
            } else {
                builder.header("Content-Type", "application/json")
                HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))
            }
        val response = http.send(builder.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString())
        assertTrue(response.statusCode() in expected, "$method $path: HTTP ${response.statusCode()}, ${response.body()}")
        return if (response.body().isBlank()) {
            mapper.nodeFactory.nullNode()
        } else if (response.statusCode() >= 400) {
            // The gateway can return a non-JSON error response.
            runCatching { mapper.readTree(response.body()) }.getOrElse { mapper.nodeFactory.textNode(response.body()) }
        } else {
            mapper.readTree(response.body())
        }
    }

    private fun stock(id: UUID): Stock {
        val values = sql("inventory_db", "SELECT quantity, reserved_quantity FROM stock WHERE product_id = '$id'")
        val (quantity, reserved) = values.split('|').map(String::toInt)
        return Stock(quantity, reserved)
    }

    private fun reservation(id: UUID): String = sql("inventory_db", "SELECT status FROM stock_reservation WHERE order_id = '$id'")

    private fun sql(
        db: String,
        query: String,
    ): String =
        compose(
            "exec",
            "-T",
            "postgres",
            "sh",
            "-c",
            "exec psql -v ON_ERROR_STOP=1 -U \"\$POSTGRES_USER\" -d \"\$1\" -At -c \"\$2\"",
            "sh",
            db,
            query,
        )

    private fun compose(vararg args: String): String {
        val output = Files.createTempFile("darkstore-e2e-", ".log")
        try {
            val process =
                ProcessBuilder(listOf("docker", "compose") + args)
                    .redirectOutput(output.toFile())
                    .redirectError(ProcessBuilder.Redirect.INHERIT)
                    .start()
            if (!process.waitFor(240, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                error("docker compose ${args.joinToString(" ")} timed out")
            }
            val result = Files.readString(output).trim()
            check(process.exitValue() == 0) { "docker compose ${args.joinToString(" ")} failed: $result" }
            return result
        } finally {
            Files.deleteIfExists(output)
        }
    }

    private data class Stock(
        val quantity: Int,
        val reserved: Int,
    ) {
        val available: Int get() = quantity - reserved
    }
}
