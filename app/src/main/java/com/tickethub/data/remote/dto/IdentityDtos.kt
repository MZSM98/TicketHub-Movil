package com.tickethub.data.remote.dto

import com.tickethub.domain.model.Role
import com.tickethub.domain.model.UserStatus
import kotlinx.serialization.Serializable

// identity.yaml

@Serializable
data class RegisterBuyerRequestDto(val name: String, val email: String, val password: String)

@Serializable
data class LoginRequestDto(val email: String, val password: String)

@Serializable
data class RefreshTokenRequestDto(val refreshToken: String)

@Serializable
data class TokenPairDto(
    val accessToken: String,
    val tokenType: String,
    val expiresIn: Long,
    val refreshToken: String,
    val refreshExpiresIn: Long,
)

/** `LoginResponse` = `TokenPair` + `user`. */
@Serializable
data class LoginResponseDto(
    val accessToken: String,
    val tokenType: String,
    val expiresIn: Long,
    val refreshToken: String,
    val refreshExpiresIn: Long,
    val user: UserDto,
)

@Serializable
data class UserDto(
    val id: Long,
    val name: String,
    val email: String,
    val role: Role,
    val status: UserStatus,
    val organizationName: String? = null,
    val employerId: Long? = null,
    val mustChangePassword: Boolean,
    val createdAt: String,
    val updatedAt: String,
    val deletedAt: String? = null,
)

@Serializable
data class ChangePasswordRequestDto(
    val currentPassword: String,
    val newPassword: String,
    /** This device's refresh token, kept valid; the server revokes all the others. */
    val refreshToken: String? = null,
)
