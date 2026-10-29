package com.tickethub.ui.auth

import com.tickethub.domain.model.Role
import com.tickethub.domain.model.User
import com.tickethub.domain.model.UserStatus
import com.tickethub.domain.repository.AuthRepository
import kotlinx.coroutines.CompletableDeferred

fun user(role: Role = Role.BUYER) = User(101, "Ana López", "ana.lopez@example.com", role, UserStatus.ACTIVE, null, false)

/** Each call records its arguments and then runs the matching answer (default: success). */
class FakeAuthRepository : AuthRepository {
    val calls = mutableListOf<String>()
    var loginAnswer: suspend () -> User = { user() }
    var registerAnswer: suspend () -> User = { user() }
    var session = false

    /** Suspends login until completed, to observe the loading state. */
    fun holdLogin(): CompletableDeferred<User> = CompletableDeferred<User>().also { gate -> loginAnswer = { gate.await() } }

    override suspend fun register(name: String, email: String, password: String): User {
        calls += "register $name $email $password"
        return registerAnswer()
    }

    override suspend fun login(email: String, password: String): User {
        calls += "login $email $password"
        return loginAnswer().also { session = true }
    }

    override fun hasSession() = session
    override suspend fun refresh() = Unit
    override suspend fun logout() {
        calls += "logout"
        session = false
    }
    override suspend fun me() = user()
    override suspend fun changePassword(currentPassword: String, newPassword: String) = Unit
}
