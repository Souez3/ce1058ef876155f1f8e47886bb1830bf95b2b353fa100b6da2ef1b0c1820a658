package com.example.darkstore

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockHttpServletRequestDsl
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.MvcResult
import org.springframework.test.web.servlet.post
import org.testcontainers.containers.PostgreSQLContainer
import kotlin.random.Random

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class IntegrationTestBase {
    @Autowired
    protected lateinit var mockMvc: MockMvc

    @Autowired
    protected lateinit var objectMapper: ObjectMapper

    companion object {
        const val TEST_PASSWORD = "password123"

        @JvmField
        @field:ServiceConnection
        val postgres: PostgreSQLContainer<*> =
            PostgreSQLContainer<Nothing>("postgres:16-alpine").apply {
                start()
                Runtime.getRuntime().addShutdownHook(Thread { stop() })
            }
    }

    protected fun json(body: Any): String = objectMapper.writeValueAsString(body)

    protected fun read(result: MvcResult): JsonNode = objectMapper.readTree(result.response.contentAsString)

    protected fun randomPhone(): String = "+79" + (1..9).joinToString("") { Random.nextInt(10).toString() }

    protected fun login(
        phone: String,
        password: String,
    ): String {
        val result =
            mockMvc
                .post("/api/v1/auth/login") {
                    contentType = MediaType.APPLICATION_JSON
                    content = json(mapOf("phone" to phone, "password" to password))
                }.andExpect { status { isOk() } }
                .andReturn()
        return read(result)["accessToken"].asText()
    }

    protected fun MockHttpServletRequestDsl.auth(token: String?) {
        token?.let { header(HttpHeaders.AUTHORIZATION, "Bearer $it") }
    }
}
