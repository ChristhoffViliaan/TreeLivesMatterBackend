package com.vp.treelivesmatter.backend.controllers

import com.vp.treelivesmatter.backend.config.JwtService
import com.vp.treelivesmatter.backend.middleware.authenticatedUserId
import com.vp.treelivesmatter.backend.models.ApiException
import com.vp.treelivesmatter.backend.models.Campaign
import com.vp.treelivesmatter.backend.models.CreateCampaignUpdateRequest
import com.vp.treelivesmatter.backend.services.CampaignService
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond

class CampaignAdminController(
    private val service: CampaignService,
    private val jwtService: JwtService
) {
    suspend fun list(call: ApplicationCall) {
        call.respond(service.listForAdmin(call.authenticatedUserId(jwtService)))
    }

    suspend fun create(call: ApplicationCall) {
        val adminId = call.authenticatedUserId(jwtService)
        call.respond(HttpStatusCode.Created, service.create(adminId, call.receive<Campaign>()))
    }

    suspend fun update(call: ApplicationCall) {
        val adminId = call.authenticatedUserId(jwtService)
        val id = call.parameters["id"] ?: throw ApiException(400, "Campaign id is required")
        val campaign = call.receive<Campaign>()
        if (campaign.id.isNotBlank() && campaign.id != id) {
            throw ApiException(400, "Campaign id in the request must match the URL")
        }
        call.respond(service.update(adminId, id, campaign.copy(id = id)))
    }

    suspend fun submit(call: ApplicationCall) {
        val adminId = call.authenticatedUserId(jwtService)
        val id = call.parameters["id"] ?: throw ApiException(400, "Campaign id is required")
        call.respond(service.submit(adminId, id))
    }

    suspend fun approve(call: ApplicationCall) {
        val adminId = call.authenticatedUserId(jwtService)
        val id = call.parameters["id"] ?: throw ApiException(400, "Campaign id is required")
        call.respond(service.approve(adminId, id))
    }

    suspend fun reject(call: ApplicationCall) {
        val adminId = call.authenticatedUserId(jwtService)
        val id = call.parameters["id"] ?: throw ApiException(400, "Campaign id is required")
        call.respond(service.reject(adminId, id))
    }

    suspend fun addUpdate(call: ApplicationCall) {
        val adminId = call.authenticatedUserId(jwtService)
        val id = call.parameters["id"] ?: throw ApiException(400, "Campaign id is required")
        val request = call.receive<CreateCampaignUpdateRequest>()
        call.respond(HttpStatusCode.Created, service.addUpdate(adminId, id, request.title, request.description))
    }
}
