package com.tickethub.ui.auth

import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Role
import com.tickethub.domain.model.User
import com.tickethub.domain.model.UserStatus
import com.tickethub.domain.repository.AuthRepository
import com.tickethub.domain.repository.ROLE_NOT_SUPPORTED
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

fun user(role: Role = Role.BUYER) = User(101, "Ana López", "ana.lopez@example.com", role, UserStatus.ACTIVE, null, false)

/** Each call records its arguments and then runs the matching answer (default: success). */
class FakeAuthRepository : AuthRepository {
    val calls = mutableListOf<String>()
    var loginAnswer: suspend () -> User = { user() }
    var registerAnswer: suspend () -> User = { user() }
    val loggedIn = MutableStateFlow(false)
    var session: Boolean
        get() = loggedIn.value
        set(value) {
            loggedIn.value = value
        }

    /** Suspends login until completed, to observe the loading state. */
    fun holdLogin(): CompletableDeferred<User> = CompletableDeferred<User>().also { gate -> loginAnswer = { gate.await() } }

    override suspend fun register(
        name: String,
        email: String,
        password: String,
        phone: String?,
        birthDate: String?,
        acceptedTerms: Boolean?,
    ): User {
        calls += "register $name $email $password ${phone ?: "-"} ${birthDate ?: "-"} ${acceptedTerms ?: false}"
        return registerAnswer()
    }

    override suspend fun login(email: String, password: String, allowedRoles: Set<Role>): User {
        calls += "login $email $password"
        val user = loginAnswer()
        if (user.role !in allowedRoles) throw ApiException(null, ROLE_NOT_SUPPORTED, "rol")
        session = true
        return user
    }

    override fun hasSession() = session
    override val isLoggedIn = loggedIn
    override suspend fun refresh() = Unit
    override suspend fun logout() {
        calls += "logout"
        session = false
    }
    var meAnswer: suspend () -> User = { user() }
    override suspend fun me() = meAnswer()
    override suspend fun changePassword(currentPassword: String, newPassword: String) = Unit

    var forgotAnswer: suspend (String) -> String = { "Si el correo está registrado, recibirás instrucciones" }
    override suspend fun forgotPassword(email: String): String {
        calls += "forgot $email"
        return forgotAnswer(email)
    }

    var resetAnswer: suspend (String, String, String) -> Unit = { _, _, _ -> }
    override suspend fun resetPassword(email: String, token: String, newPassword: String) {
        calls += "reset $email $token $newPassword"
        resetAnswer(email, token, newPassword)
    }
}
