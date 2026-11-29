package com.example.darkstore

import com.example.darkstore.application.exceptions.GlobalExceptionHandler
import com.example.darkstore.dataAccess.models.Stock
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import java.util.UUID

class ExceptionHandlingTest : IntegrationTestBase() {
    @Test
    fun `unknown path returns 404`() {
        mockMvc
            .get("/api/v1/no-such-endpoint") { auth(adminToken()) }
            .andExpect {
                status { isNotFound() }
                jsonPath("$.message") { value("Resource not found") }
            }
    }

    @Test
    fun `malformed json returns 400`() {
        mockMvc
            .post("/api/v1/auth/login") {
                contentType = MediaType.APPLICATION_JSON
                content = "{ this is not json"
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.message") { value("Malformed request body") }
            }
    }

    @Test
    fun `missing request parameter returns 400`() {
        mockMvc
            .patch("/api/v1/orders/${UUID.randomUUID()}/status") { auth(adminToken()) }
            .andExpect {
                status { isBadRequest() }
                jsonPath("$.message") { value("Missing parameter 'status'") }
            }
    }

    @Test
    fun `unsupported method returns 405`() {
        mockMvc
            .delete("/api/v1/auth/login")
            .andExpect { status { isMethodNotAllowed() } }
    }

    @Test
    fun `invalid uuid in path returns 400`() {
        mockMvc
            .get("/api/v1/products/not-a-uuid")
            .andExpect {
                status { isBadRequest() }
                jsonPath("$.message") { value("Invalid value for parameter 'id'") }
            }
    }

    @Test
    fun `optimistic lock failure maps to 409`() {
        val handler = GlobalExceptionHandler()
        val request = MockHttpServletRequest().apply { requestURI = "/api/v1/orders" }

        val response =
            handler.handleOptimisticLock(
                ObjectOptimisticLockingFailureException(Stock::class.java, UUID.randomUUID()),
                request,
            )

        assertEquals(409, response.statusCode.value())
        assertEquals("Resource was modified concurrently, please retry", response.body?.message)
    }

    @Test
    fun `unexpected exception maps to 500 and does not leak details`() {
        val handler = GlobalExceptionHandler()
        val request = MockHttpServletRequest().apply { requestURI = "/api/v1/orders" }

        val response = handler.handleUnexpected(RuntimeException("secret internal detail"), request)

        assertEquals(500, response.statusCode.value())
        assertEquals("Internal server error", response.body?.message)
        assertFalse(response.body.toString().contains("secret internal detail"))
    }
}
