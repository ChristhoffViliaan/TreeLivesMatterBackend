package com.vp.treelivesmatter.backend.controllers

import com.vp.treelivesmatter.backend.config.JwtService
import com.vp.treelivesmatter.backend.middleware.authenticatedUserId
import com.vp.treelivesmatter.backend.models.ApiException
import com.vp.treelivesmatter.backend.models.CreateDonationRequest
import com.vp.treelivesmatter.backend.services.DonationService
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond

class DonationController(private val service: DonationService, private val jwt: JwtService) {
    suspend fun create(call: ApplicationCall) {
        val userId = call.authenticatedUserId(jwt)
        call.respond(HttpStatusCode.Created, service.create(userId, call.receive<CreateDonationRequest>()))
    }

    suspend fun list(call: ApplicationCall) = call.respond(service.list(call.authenticatedUserId(jwt)))

    suspend fun get(call: ApplicationCall) {
        val id = call.parameters["id"] ?: throw ApiException(400, "Donation id is required")
        call.respond(service.get(call.authenticatedUserId(jwt), id))
    }

    suspend fun paymentById(call: ApplicationCall) {
        val id = call.parameters["id"] ?: throw ApiException(400, "Payment id is required")
        call.respond(service.payment(call.authenticatedUserId(jwt), id))
    }

    suspend fun paymentForDonation(call: ApplicationCall) {
        val id = call.parameters["donationId"] ?: throw ApiException(400, "Donation id is required")
        call.respond(service.paymentForDonation(call.authenticatedUserId(jwt), id))
    }
}
