package com.vp.treelivesmatter.backend.services

import com.vp.treelivesmatter.backend.config.JwtService
import com.vp.treelivesmatter.backend.models.ApiException
import com.vp.treelivesmatter.backend.models.AuthResponse
import com.vp.treelivesmatter.backend.models.LoginRequest
import com.vp.treelivesmatter.backend.models.RegisterRequest
import com.vp.treelivesmatter.backend.repositories.BackendRepository
import com.vp.treelivesmatter.backend.validation.RequestValidation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mindrot.jbcrypt.BCrypt
import java.sql.SQLException

class AuthService(
    private val repository: BackendRepository,
    private val jwtService: JwtService
) {
    suspend fun register(request: RegisterRequest): AuthResponse = withContext(Dispatchers.IO) {
        val email = RequestValidation.normalizeAndValidateEmail(request.email)
        val password = request.password
        RequestValidation.validatePassword(password)
        val displayName = RequestValidation.validateDisplayName(request.displayName)

        val user = try {
            repository.registerUser(email, BCrypt.hashpw(password, BCrypt.gensalt(12)), displayName)
        } catch (error: SQLException) {
            if (error.sqlState == "23505") throw ApiException(409, "Email is already registered")
            throw error
        }
        AuthResponse(jwtService.createToken(user.id), user.profile)
    }

    suspend fun login(request: LoginRequest): AuthResponse = withContext(Dispatchers.IO) {
        val email = RequestValidation.normalizeAndValidateEmail(request.email)
        RequestValidation.validateLoginPassword(request.password)
        val user = repository.findUserByEmail(email)
            ?: throw ApiException(401, "Invalid email or password")
        val matches = try { BCrypt.checkpw(request.password, user.passwordHash) } catch (_: IllegalArgumentException) { false }
        if (!matches) throw ApiException(401, "Invalid email or password")
        AuthResponse(jwtService.createToken(user.id), user.profile)
    }

}
