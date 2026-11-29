package com.example.darkstore

import com.example.darkstore.application.services.ProductService
import com.example.darkstore.application.services.StockService
import com.example.darkstore.dataAccess.models.CategoryEnum
import com.example.darkstore.dataAccess.models.Product
import com.example.darkstore.dataAccess.models.RoleEnum
import com.example.darkstore.dataAccess.models.Stock
import com.example.darkstore.dataAccess.repositories.StockRepository
import com.fasterxml.jackson.databind.ObjectMapper
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.io.Decoders
import io.jsonwebtoken.security.Keys
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.http.HttpHeaders
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockHttpServletRequestDsl
import org.springframework.test.web.servlet.MockMvc
import org.testcontainers.containers.PostgreSQLContainer
import java.math.BigDecimal
import java.time.Instant
import java.util.Date
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class IntegrationTestBase {
    @Autowired protected lateinit var mockMvc: MockMvc

    @Autowired protected lateinit var objectMapper: ObjectMapper

    @Autowired protected lateinit var productService: ProductService

    @Autowired protected lateinit var stockService: StockService

    @Autowired protected lateinit var stockRepository: StockRepository

    @Value("\${app.security.jwt.secret}")
    private lateinit var secret: String

    companion object {
        @JvmField
        @field:ServiceConnection
        val postgres: PostgreSQLContainer<*> =
            PostgreSQLContainer<Nothing>("postgres:16-alpine").apply {
                start()
                Runtime.getRuntime().addShutdownHook(Thread { stop() })
            }
    }

    data class TestUser(
        val token: String,
    )

    protected fun json(body: Any): String = objectMapper.writeValueAsString(body)

    protected fun createUserAndLogin(role: RoleEnum): TestUser =
        TestUser(
            Jwts
                .builder()
                .subject(UUID.randomUUID().toString())
                .claim("role", role.name)
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(900)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret)))
                .compact(),
        )

    protected fun adminToken(): String = createUserAndLogin(RoleEnum.SYSTEM_ADMIN).token

    protected fun MockHttpServletRequestDsl.auth(token: String?) {
        token?.let { header(HttpHeaders.AUTHORIZATION, "Bearer $it") }
    }

    protected fun createProduct(
        price: String = "100.00",
        quantity: Int = 10,
    ): UUID {
        val product =
            Product(
                name = "Test product ${UUID.randomUUID()}",
                price = BigDecimal(price),
                category = CategoryEnum.GROCERY,
            )
        val id = requireNotNull(productService.create(product).id)
        if (quantity > 0) stockService.addStock(id, quantity, null)
        return id
    }

    protected fun stockOf(productId: UUID): Stock = requireNotNull(stockRepository.findByProductId(productId))
}
