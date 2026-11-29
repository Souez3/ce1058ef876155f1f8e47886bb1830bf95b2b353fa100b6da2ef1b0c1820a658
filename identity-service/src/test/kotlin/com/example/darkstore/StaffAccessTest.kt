package com.example.darkstore

import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.post

class StaffAccessTest : IntegrationTestBase() {
    @Test
    fun `only administrator can create staff`() {
        val staff =
            mapOf(
                "firstName" to "Manager",
                "phone" to randomPhone(),
                "password" to TEST_PASSWORD,
                "role" to "MANAGER",
            )
        val clientPhone = randomPhone()
        mockMvc
            .post("/api/v1/auth/register") {
                contentType = MediaType.APPLICATION_JSON
                content = json(mapOf("firstName" to "Client", "phone" to clientPhone, "password" to TEST_PASSWORD))
            }.andExpect { status { isCreated() } }
        val clientToken = login(clientPhone, TEST_PASSWORD)
        mockMvc
            .post("/api/v1/users/staff") {
                contentType = MediaType.APPLICATION_JSON
                content = json(staff)
                auth(clientToken)
            }.andExpect { status { isForbidden() } }
        val adminToken = login("+70000000001", "admin123")
        mockMvc
            .post("/api/v1/users/staff") {
                contentType = MediaType.APPLICATION_JSON
                content = json(staff)
                auth(adminToken)
            }.andExpect {
                status { isCreated() }
                jsonPath("$.role") { value("MANAGER") }
            }
    }
}
