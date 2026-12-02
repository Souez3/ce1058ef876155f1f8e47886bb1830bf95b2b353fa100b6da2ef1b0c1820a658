package com.example.darkstore.presentation.grpc

import com.example.darkstore.application.exceptions.EntityNotFoundException
import com.example.darkstore.application.services.UserService
import com.example.darkstore.contracts.identity.GetUserRequest
import com.example.darkstore.contracts.identity.IdentityRpcGrpcKt
import com.example.darkstore.contracts.identity.UserSnapshot
import io.grpc.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class IdentityGrpcEndpoint(
    private val userService: UserService,
) : IdentityRpcGrpcKt.IdentityRpcCoroutineImplBase() {
    override suspend fun getUser(request: GetUserRequest): UserSnapshot =
        withContext(Dispatchers.IO) {
            val id =
                try {
                    UUID.fromString(request.userId)
                } catch (_: IllegalArgumentException) {
                    throw Status.INVALID_ARGUMENT.withDescription("Invalid user ID").asRuntimeException()
                }

            val user =
                try {
                    userService.findById(id)
                } catch (_: EntityNotFoundException) {
                    throw Status.NOT_FOUND.withDescription("User not found").asRuntimeException()
                }

            if (user.removed) {
                throw Status.NOT_FOUND.withDescription("User not found").asRuntimeException()
            }

            UserSnapshot
                .newBuilder()
                .setUserId(id.toString())
                .setPhone(user.phone)
                .setRole(user.role.name)
                .build()
        }
}
