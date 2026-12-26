package com.vp.treelivesmatter.backend.middleware

import com.vp.treelivesmatter.backend.config.JwtService
import com.vp.treelivesmatter.backend.models.ApiException
import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall

fun ApplicationCall.authenticatedUserId(jwtService: JwtService): String {
    val header = request.headers[HttpHeaders.Authorization]
        ?: throw ApiException(401, "Access token required")
    val match = Regex("(?i)^Bearer\\s+(\\S+)$").matchEntire(header)
        ?: throw ApiException(401, "Access token required")
    return jwtService.verify(match.groupValues[1])
        ?: throw ApiException(401, "Invalid or expired access token")
}
