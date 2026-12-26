package com.vp.treelivesmatter.backend.controllers

import com.vp.treelivesmatter.backend.config.JwtService
import com.vp.treelivesmatter.backend.middleware.authenticatedUserId
import com.vp.treelivesmatter.backend.models.ApiException
import com.vp.treelivesmatter.backend.services.TreeService
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond

class TreeController(private val service: TreeService, private val jwt: JwtService) {
    suspend fun list(call: ApplicationCall) = call.respond(service.listForUser(call.authenticatedUserId(jwt)))

    suspend fun updates(call: ApplicationCall) {
        val id = call.parameters["id"] ?: throw ApiException(400, "Tree id is required")
        call.respond(service.updates(call.authenticatedUserId(jwt), id))
    }
}
