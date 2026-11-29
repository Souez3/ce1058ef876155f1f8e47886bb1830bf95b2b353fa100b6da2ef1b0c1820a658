package com.example.darkstore.application.services

import com.example.darkstore.application.exceptions.EntityNotFoundException
import com.example.darkstore.common.PhoneNormalizer
import com.example.darkstore.dataAccess.models.RoleEnum
import com.example.darkstore.dataAccess.models.User
import com.example.darkstore.dataAccess.repositories.UserRepository
import com.example.darkstore.presentation.dto.objects.auth.RegisterRequest
import com.example.darkstore.presentation.dto.objects.user.UserUpdateRequest
import com.example.darkstore.security.SecurityUtils
import org.springframework.data.repository.findByIdOrNull
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class UserService(
    private val userRepository: UserRepository,
    private val passwordEncoder: PasswordEncoder,
) {
    fun findById(id: UUID): User = userRepository.findByIdOrNull(id) ?: throw EntityNotFoundException("User not found: $id")

    fun getCurrentUser(): User {
        val userId =
            SecurityUtils.getCurrentUserId()
                ?: throw AccessDeniedException("Not authenticated")
        return findById(userId)
    }

    fun findAll(): List<User> = userRepository.findAll()

    @Transactional
    fun registerClient(request: RegisterRequest): User = createUser(request, RoleEnum.CLIENT)

    @Transactional
    fun createStaff(
        request: RegisterRequest,
        role: RoleEnum,
    ): User {
        require(role != RoleEnum.CLIENT) { "Use register endpoint for clients" }
        return createUser(request, role)
    }

    private fun createUser(
        request: RegisterRequest,
        role: RoleEnum,
    ): User {
        val phone = PhoneNormalizer.normalize(request.phone)
        val email = request.email?.trim()?.takeIf { it.isNotEmpty() }

        require(!userRepository.existsByPhone(phone)) { "User with this phone already exists" }
        if (email != null) {
            require(!userRepository.existsByEmailIgnoreCase(email)) { "User with this email already exists" }
        }

        val user =
            User(
                firstName = request.firstName,
                lastName = request.lastName,
                email = email,
                phone = phone,
                passwordHash = passwordEncoder.encode(request.password),
                role = role,
            )
        return userRepository.save(user)
    }

    @Transactional
    fun updateCurrentUser(request: UserUpdateRequest): User {
        val user = getCurrentUser()

        request.firstName?.takeIf { it.isNotBlank() }?.let { user.firstName = it }
        request.lastName?.let { user.lastName = it }

        val newEmail = request.email?.trim()
        if (!newEmail.isNullOrEmpty() && !newEmail.equals(user.email, ignoreCase = true)) {
            require(!userRepository.existsByEmailIgnoreCase(newEmail)) { "Email already in use" }
            user.email = newEmail
        }
        return userRepository.save(user)
    }

    @Transactional
    fun changePassword(
        currentPassword: String,
        newPassword: String,
    ) {
        val user = getCurrentUser()
        require(passwordEncoder.matches(currentPassword, user.passwordHash)) { "Current password is incorrect" }
        user.passwordHash = passwordEncoder.encode(newPassword)
        userRepository.save(user)
    }
}
