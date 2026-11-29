package com.example.mykku.auth.support

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.jsonwebtoken.Jwts
import org.springframework.http.MediaType
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import java.util.Date

object AppleIdTokenFixtures {

    const val ISSUER = "https://appleid.apple.com"
    const val KID = "p09-kid-1"
    const val ROTATED_KID = "p09-kid-2"
    const val SPARE_KID = "p09-kid-3"
    const val UNKNOWN_KID = "p09-kid-unknown"
    const val SUB = "p09.apple-sub.0001"
    const val EMAIL = "p09-apple@privaterelay.appleid.com"
    val SIGNING_KEY: KeyPair = rsaKeyPair()
    val ROTATED_KEY: KeyPair = rsaKeyPair()
    val SPARE_KEY: KeyPair = rsaKeyPair()

    private val MAPPER = jacksonObjectMapper()
    private const val MINUTE_MILLIS = 60_000L

    data class Claims(
        val kid: String? = KID,
        val issuer: String? = ISSUER,
        val subject: String? = SUB,
        val email: String? = EMAIL,
        val audience: List<String>? = null,
        val singleAudience: String? = null,
        val expiresAt: Date? = minutesFromNow(10),
        val signer: PrivateKey = SIGNING_KEY.private
    )

    fun idToken(claims: Claims = Claims()): String = Jwts.builder()
        .header().keyId(claims.kid).and()
        .issuer(claims.issuer)
        .subject(claims.subject)
        .claim("email", claims.email)
        .apply { claims.audience?.let { audience().add(it).and() } }
        .apply { claims.singleAudience?.let { audience().single(it) } }
        .expiration(claims.expiresAt)
        .signWith(claims.signer)
        .compact()

    fun jwks(vararg keys: Pair<String, KeyPair>): ResponseCreator =
        withSuccess(jwksBody(*keys), MediaType.APPLICATION_JSON)

    fun jwksBody(vararg keys: Pair<String, KeyPair>): String =
        MAPPER.writeValueAsString(mapOf("keys" to keys.map { (kid, pair) -> jwk(kid, pair) }))

    fun jwk(kid: String, pair: KeyPair): Map<String, String> {
        val key = pair.public as RSAPublicKey
        return mapOf(
            "kty" to "RSA", "kid" to kid, "use" to "sig", "alg" to "RS256",
            "n" to unsignedBase64Url(key.modulus), "e" to unsignedBase64Url(key.publicExponent)
        )
    }

    fun jwksOfEntries(vararg entries: Map<String, String>): ResponseCreator =
        withSuccess(MAPPER.writeValueAsString(mapOf("keys" to entries.toList())), MediaType.APPLICATION_JSON)

    fun minutesFromNow(minutes: Long): Date = Date(System.currentTimeMillis() + minutes * MINUTE_MILLIS)

    fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun unsignedBase64Url(value: BigInteger): String {
        val bytes = value.toByteArray()
        val unsigned = if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
        return base64Url(unsigned)
    }

    private fun rsaKeyPair(): KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
}
