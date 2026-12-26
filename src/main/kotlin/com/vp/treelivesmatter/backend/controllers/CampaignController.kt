package com.vp.treelivesmatter.backend.controllers

import com.vp.treelivesmatter.backend.models.ApiException
import com.vp.treelivesmatter.backend.services.CampaignService
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond

class CampaignController(private val service: CampaignService) {
    suspend fun list(call: ApplicationCall) = call.respond(service.listActive())

    suspend fun get(call: ApplicationCall) {
        val id = call.parameters["id"] ?: throw ApiException(400, "Campaign id is required")
        call.respond(service.getById(id) ?: throw ApiException(404, "Campaign not found"))
    }
}
