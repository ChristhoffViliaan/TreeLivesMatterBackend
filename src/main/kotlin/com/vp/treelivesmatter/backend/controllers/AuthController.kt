package com.vp.treelivesmatter.backend.controllers

import com.vp.treelivesmatter.backend.middleware.LoginRateLimiter
import com.vp.treelivesmatter.backend.models.LoginRequest
import com.vp.treelivesmatter.backend.models.RegisterRequest
import com.vp.treelivesmatter.backend.services.AuthService
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.origin
import io.ktor.server.request.receive
import io.ktor.server.response.respond

class AuthController(private val service: AuthService) {
    private val loginRateLimiter = LoginRateLimiter()

    suspend fun register(call: ApplicationCall) {
        val request = call.receive<RegisterRequest>()
        call.respond(HttpStatusCode.Created, service.register(request))
    }

    suspend fun login(call: ApplicationCall) {
        val request = call.receive<LoginRequest>()
        val key = "${call.request.origin.remoteHost}:${request.email.trim().lowercase()}"
        loginRateLimiter.check(key)
        val response = service.login(request)
        loginRateLimiter.reset(key)
        call.respond(response)
    }
}
