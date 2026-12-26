package com.vp.treelivesmatter.backend.controllers

import com.vp.treelivesmatter.backend.config.JwtService
import com.vp.treelivesmatter.backend.middleware.authenticatedUserId
import com.vp.treelivesmatter.backend.models.ApiException
import com.vp.treelivesmatter.backend.services.LeafPointService
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond

class LeafPointController(private val service: LeafPointService, private val jwt: JwtService) {
    suspend fun transactions(call: ApplicationCall) = call.respond(service.transactions(call.authenticatedUserId(jwt)))
    suspend fun balance(call: ApplicationCall) = call.respond(service.balance(call.authenticatedUserId(jwt)))
    suspend fun rewards(call: ApplicationCall) = call.respond(service.rewards())

    suspend fun redeem(call: ApplicationCall) {
        val id = call.parameters["id"] ?: throw ApiException(400, "Reward id is required")
        call.respond(service.redeem(call.authenticatedUserId(jwt), id))
    }
}
