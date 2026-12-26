package com.vp.treelivesmatter.backend.controllers

import com.vp.treelivesmatter.backend.config.JwtService
import com.vp.treelivesmatter.backend.middleware.authenticatedUserId
import com.vp.treelivesmatter.backend.models.ApiException
import com.vp.treelivesmatter.backend.models.PaymentReviewRequest
import com.vp.treelivesmatter.backend.services.DonationService
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond

class PaymentAdminController(
    private val service: DonationService,
    private val jwtService: JwtService
) {
    suspend fun pending(call: ApplicationCall) {
        val adminId = call.authenticatedUserId(jwtService)
        call.respond(service.pendingAdminReviews(adminId))
    }

    suspend fun approve(call: ApplicationCall) {
        val adminId = call.authenticatedUserId(jwtService)
        val paymentId = call.parameters["id"] ?: throw ApiException(400, "Payment id is required")
        val request = call.receive<PaymentReviewRequest>()
        call.respond(HttpStatusCode.OK, service.approvePayment(adminId, paymentId, request.note))
    }

    suspend fun reject(call: ApplicationCall) {
        val adminId = call.authenticatedUserId(jwtService)
        val paymentId = call.parameters["id"] ?: throw ApiException(400, "Payment id is required")
        val request = call.receive<PaymentReviewRequest>()
        call.respond(HttpStatusCode.OK, service.rejectPayment(adminId, paymentId, request.note))
    }
}
