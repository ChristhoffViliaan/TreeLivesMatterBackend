package com.vp.treelivesmatter.backend

import com.vp.treelivesmatter.backend.config.DatabaseFactory
import com.vp.treelivesmatter.backend.config.JwtService
import com.vp.treelivesmatter.backend.middleware.configureErrorHandling
import com.vp.treelivesmatter.backend.repositories.BackendRepository
import com.vp.treelivesmatter.backend.routes.apiRoutes
import com.vp.treelivesmatter.backend.services.*
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import org.slf4j.event.Level
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull()?.takeIf { it in 1..65535 } ?: 8080
    embeddedServer(Netty, host = "0.0.0.0", port = port, module = Application::module).start(wait = true)
}

fun Application.module() {
    val jwtSecret = System.getenv("JWT_SECRET")
        ?: error("JWT_SECRET environment variable is required")
    require(jwtSecret.length >= 32) { "JWT_SECRET must contain at least 32 characters" }

    DatabaseFactory.initialize()

    val jwtService = JwtService(jwtSecret)
    val repository = BackendRepository()
    val expiryLogger = LoggerFactory.getLogger("PaymentExpiry")
    val expiryExecutor = Executors.newSingleThreadScheduledExecutor()
    val expiryTask = expiryExecutor.scheduleAtFixedRate(
        {
            try {
                repository.expireOverduePayments()
            } catch (error: Throwable) {
                expiryLogger.error("Could not expire overdue payments", error)
            }
        },
        60L,
        60L,
        TimeUnit.SECONDS
    )
    environment.monitor.subscribe(ApplicationStopped) {
        expiryTask.cancel(false)
        expiryExecutor.shutdownNow()
        DatabaseFactory.close()
    }

    val authService = AuthService(repository, jwtService)
    val campaignService = CampaignService(repository)
    val userService = UserService(repository)
    val donationService = DonationService(repository)
    val treeService = TreeService(repository)
    val leafPointService = LeafPointService(repository)

    install(CallLogging) { level = Level.INFO }
    install(ContentNegotiation) {
        json(Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            explicitNulls = true
            encodeDefaults = true
        })
    }
    install(CORS) {
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Patch)
        allowMethod(HttpMethod.Delete)
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Accept)
        allowCredentials = false
        val allowedHosts = System.getenv("CORS_ALLOWED_HOSTS")
            ?.split(',')?.map(String::trim)?.filter(String::isNotBlank)
            .orEmpty()
        if (allowedHosts.isEmpty()) {
            allowHost("localhost", schemes = listOf("http", "https"))
            allowHost("127.0.0.1", schemes = listOf("http", "https"))
        } else {
            allowedHosts.forEach { allowHost(it, schemes = listOf("http", "https")) }
        }
    }
    configureErrorHandling()

    routing {
        apiRoutes(
            authService = authService,
            campaignService = campaignService,
            userService = userService,
            donationService = donationService,
            treeService = treeService,
            leafPointService = leafPointService,
            jwtService = jwtService
        )
    }
}
