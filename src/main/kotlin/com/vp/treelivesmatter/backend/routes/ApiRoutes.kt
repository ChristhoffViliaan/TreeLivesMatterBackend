package com.vp.treelivesmatter.backend.routes

import com.vp.treelivesmatter.backend.config.JwtService
import com.vp.treelivesmatter.backend.controllers.*
import com.vp.treelivesmatter.backend.services.*
import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route

fun Route.apiRoutes(
    authService: AuthService,
    campaignService: CampaignService,
    userService: UserService,
    donationService: DonationService,
    treeService: TreeService,
    leafPointService: LeafPointService,
    jwtService: JwtService
) {
    val auth = AuthController(authService)
    val campaigns = CampaignController(campaignService)
    val campaignAdmin = CampaignAdminController(campaignService, jwtService)
    val users = UserController(userService, jwtService)
    val donations = DonationController(donationService, jwtService)
    val paymentAdmin = PaymentAdminController(donationService, jwtService)
    val trees = TreeController(treeService, jwtService)
    val leafPoints = LeafPointController(leafPointService, jwtService)

    route("/api") {
        get("/health") {
            call.respond(mapOf("status" to "ok", "service" to "TreeLivesMatter API"))
        }

        route("/auth") {
            post("/register") { auth.register(call) }
            post("/login") { auth.login(call) }
        }

        route("/campaigns") {
            get { campaigns.list(call) }
            get("/{id}") { campaigns.get(call) }
        }

        route("/admin/campaigns") {
            get { campaignAdmin.list(call) }
            post { campaignAdmin.create(call) }
            put("/{id}") { campaignAdmin.update(call) }
            post("/{id}/submit") { campaignAdmin.submit(call) }
            post("/{id}/approve") { campaignAdmin.approve(call) }
            post("/{id}/reject") { campaignAdmin.reject(call) }
            post("/{id}/updates") { campaignAdmin.addUpdate(call) }
        }

        route("/profile") {
            get { users.getProfile(call) }
            put { users.updateProfile(call) }
        }

        route("/donations") {
            get { donations.list(call) }
            post { donations.create(call) }
            get("/{id}") { donations.get(call) }
        }

        route("/payments") {
            get("/by-donation/{donationId}") { donations.paymentForDonation(call) }
            get("/{id}") { donations.paymentById(call) }
        }

        route("/admin/payments") {
            get("/pending") { paymentAdmin.pending(call) }
            post("/{id}/approve") { paymentAdmin.approve(call) }
            post("/{id}/reject") { paymentAdmin.reject(call) }
        }

        route("/trees") {
            get { trees.list(call) }
            get("/{id}/updates") { trees.updates(call) }
        }

        route("/leaf-points") {
            get("/balance") { leafPoints.balance(call) }
            get("/transactions") { leafPoints.transactions(call) }
        }

        route("/rewards") {
            get { leafPoints.rewards(call) }
            post("/{id}/redeem") { leafPoints.redeem(call) }
        }
    }
}
