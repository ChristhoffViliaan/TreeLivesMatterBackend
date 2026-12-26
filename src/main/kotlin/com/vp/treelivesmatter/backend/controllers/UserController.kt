package com.vp.treelivesmatter.backend.controllers

import com.vp.treelivesmatter.backend.config.JwtService
import com.vp.treelivesmatter.backend.middleware.authenticatedUserId
import com.vp.treelivesmatter.backend.models.ApiException
import com.vp.treelivesmatter.backend.models.ProfileUpdateRequest
import com.vp.treelivesmatter.backend.models.UserConsent
import com.vp.treelivesmatter.backend.services.UserService
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonPrimitive

class UserController(private val service: UserService, private val jwt: JwtService) {
    suspend fun getProfile(call: ApplicationCall) = call.respond(service.getProfile(call.authenticatedUserId(jwt)))

    suspend fun updateProfile(call: ApplicationCall) {
        val userId = call.authenticatedUserId(jwt)
        val body = call.receive<JsonObject>()
        val displayName = body["displayName"]?.jsonPrimitive?.contentOrNull
            ?: throw ApiException(400, "displayName is required")
        val imageElement = body["profileImageUri"]
        val profileImageUri = when (imageElement) {
            null, JsonNull -> null
            else -> imageElement.jsonPrimitive.contentOrNull
        }
        val clearProfileImage = body["clearProfileImage"]?.jsonPrimitive?.booleanOrNull
            ?: (imageElement === JsonNull)
        val consent = body["consent"]?.let { Json.decodeFromJsonElement<UserConsent>(it) }
        val request = ProfileUpdateRequest(
            displayName = displayName,
            profileImageUri = profileImageUri,
            clearProfileImage = clearProfileImage,
            consent = consent
        )
        call.respond(service.updateProfile(userId, request))
    }
}
