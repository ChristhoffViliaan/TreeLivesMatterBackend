package com.vp.treelivesmatter.backend.services

import com.vp.treelivesmatter.backend.models.ApiException
import com.vp.treelivesmatter.backend.models.ProfileUpdateRequest
import com.vp.treelivesmatter.backend.models.UserProfile
import com.vp.treelivesmatter.backend.repositories.BackendRepository
import com.vp.treelivesmatter.backend.validation.RequestValidation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class UserService(private val repository: BackendRepository) {
    suspend fun getProfile(userId: String): UserProfile = withContext(Dispatchers.IO) {
        repository.findUserById(userId)?.profile ?: throw ApiException(404, "User profile not found")
    }

    suspend fun updateProfile(userId: String, request: ProfileUpdateRequest): UserProfile = withContext(Dispatchers.IO) {
        if (request.clearProfileImage && request.profileImageUri != null) {
            throw ApiException(400, "Choose either profileImageUri or clearProfileImage")
        }
        val normalized = request.copy(
            displayName = RequestValidation.validateDisplayName(request.displayName),
            profileImageUri = RequestValidation.validateProfileImageUri(request.profileImageUri)
        )
        repository.updateProfile(userId, normalized)
    }
}
