package com.vp.treelivesmatter.backend.middleware

import com.vp.treelivesmatter.backend.models.ApiException
import java.util.concurrent.ConcurrentHashMap

class LoginRateLimiter(
    private val maxAttempts: Int = 10,
    private val windowMillis: Long = 15L * 60L * 1000L
) {
    private data class AttemptWindow(val startedAt: Long, val attempts: Int)

    private val windows = ConcurrentHashMap<String, AttemptWindow>()

    fun check(key: String) {
        val currentTime = System.currentTimeMillis()
        val window = windows.compute(key) { _, existing ->
            if (existing == null || currentTime - existing.startedAt >= windowMillis) {
                AttemptWindow(currentTime, 1)
            } else {
                existing.copy(attempts = existing.attempts + 1)
            }
        } ?: AttemptWindow(currentTime, 1)
        if (window.attempts > maxAttempts) {
            throw ApiException(429, "Too many login attempts. Try again later.")
        }
        if (windows.size > 20_000) {
            windows.entries.removeIf { currentTime - it.value.startedAt >= windowMillis }
        }
    }

    fun reset(key: String) {
        windows.remove(key)
    }
}
