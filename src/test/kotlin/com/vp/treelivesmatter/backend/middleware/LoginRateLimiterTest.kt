package com.vp.treelivesmatter.backend.middleware

import com.vp.treelivesmatter.backend.models.ApiException
import kotlin.test.Test
import kotlin.test.assertFailsWith

class LoginRateLimiterTest {
    @Test
    fun blocksAttemptsAfterLimitAndAllowsReset() {
        val limiter = LoginRateLimiter(maxAttempts = 2, windowMillis = 60_000)
        limiter.check("client")
        limiter.check("client")
        assertFailsWith<ApiException> { limiter.check("client") }
        limiter.reset("client")
        limiter.check("client")
    }
}
