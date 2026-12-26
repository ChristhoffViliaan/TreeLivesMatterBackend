package com.vp.treelivesmatter.backend.controllers

import com.vp.treelivesmatter.backend.config.JwtService
import com.vp.treelivesmatter.backend.middleware.authenticatedUserId
import com.vp.treelivesmatter.backend.models.ProfileUpdateRequest
import com.vp.treelivesmatter.backend.services.UserService
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond

class UserController(private val service: UserService, private val jwt: JwtService) {
    suspend fun getProfile(call: ApplicationCall) = call.respond(service.getProfile(call.authenticatedUserId(jwt)))

    suspend fun updateProfile(call: ApplicationCall) {
        val userId = call.authenticatedUserId(jwt)
        call.respond(service.updateProfile(userId, call.receive<ProfileUpdateRequest>()))
    }
}
