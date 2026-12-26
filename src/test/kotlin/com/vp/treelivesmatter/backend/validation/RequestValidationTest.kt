package com.vp.treelivesmatter.backend.validation

import com.vp.treelivesmatter.backend.models.ApiException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RequestValidationTest {
    @Test
    fun acceptsPasswordAtBcryptByteLimit() {
        val password = "😀".repeat(18)
        RequestValidation.validatePassword(password)
    }

    @Test
    fun rejectsPasswordOverBcryptByteLimit() {
        val password = "😀".repeat(19)
        assertFailsWith<ApiException> { RequestValidation.validatePassword(password) }
    }

    @Test
    fun acceptsAnHttpsProfileImageUri() {
        assertEquals("https://example.com/image.png", RequestValidation.validateProfileImageUri("https://example.com/image.png"))
    }

    @Test
    fun normalizesReviewNote() {
        assertEquals("Verified receipt", RequestValidation.validateReviewNote("  Verified receipt  "))
    }
}
