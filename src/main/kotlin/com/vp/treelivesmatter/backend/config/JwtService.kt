package com.vp.treelivesmatter.backend.config

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.exceptions.JWTVerificationException
import java.util.Date

class JwtService(secret: String) {
    private val issuer = "treelivesmatter-api"
    private val algorithm = Algorithm.HMAC256(secret)
    private val verifier = JWT.require(algorithm).withIssuer(issuer).build()

    fun createToken(userId: String): String {
        val now = System.currentTimeMillis()
        return JWT.create()
            .withIssuer(issuer)
            .withSubject(userId)
            .withIssuedAt(Date(now))
            .withExpiresAt(Date(now + 60L * 60L * 1000L))
            .sign(algorithm)
    }

    fun verify(token: String): String? = try {
        verifier.verify(token).subject?.takeIf(String::isNotBlank)
    } catch (_: JWTVerificationException) {
        null
    }
}
