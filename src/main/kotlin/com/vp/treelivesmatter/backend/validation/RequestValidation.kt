package com.vp.treelivesmatter.backend.validation

import com.vp.treelivesmatter.backend.models.ApiException
import java.nio.charset.StandardCharsets

object RequestValidation {
    private val emailPattern = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    fun normalizeAndValidateEmail(value: String): String {
        val normalized = value.trim().lowercase()
        if (!emailPattern.matches(normalized) || normalized.length > 254) {
            throw ApiException(400, "A valid email address is required")
        }
        return normalized
    }

    fun validatePassword(value: String) {
        val byteLength = value.toByteArray(StandardCharsets.UTF_8).size
        if (byteLength !in 9..72) {
            throw ApiException(400, "Password must contain between 9 and 72 UTF-8 bytes")
        }
    }

    fun validateLoginPassword(value: String) {
        val byteLength = value.toByteArray(StandardCharsets.UTF_8).size
        if (byteLength !in 1..72) {
            throw ApiException(400, "Password must contain between 1 and 72 UTF-8 bytes")
        }
    }

    fun validateDisplayName(value: String): String {
        val normalized = value.trim()
        if (normalized.isBlank() || normalized.length > 80) {
            throw ApiException(400, "displayName must contain 1 to 80 characters")
        }
        return normalized
    }

    fun validateProfileImageUri(value: String?): String? {
        val normalized = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
        if (normalized.length > 2048 || !(normalized.startsWith("https://") || normalized.startsWith("http://") || normalized.startsWith("content://"))) {
            throw ApiException(400, "profileImageUri must be a valid HTTP or content URI")
        }
        return normalized
    }

    fun validateReviewNote(value: String?): String? {
        val normalized = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
        if (normalized.length > 500) throw ApiException(400, "Review note must not exceed 500 characters")
        return normalized
    }

    fun validateTreeCount(value: Int) {
        if (value !in 1..500) throw ApiException(400, "treeCount must be between 1 and 500")
    }
}
