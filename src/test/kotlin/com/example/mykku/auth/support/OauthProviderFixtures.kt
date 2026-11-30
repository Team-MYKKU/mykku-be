package com.example.mykku.auth.support

import com.example.mykku.member.domain.vo.SocialProvider
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.jsonwebtoken.Jwts
import java.math.BigInteger
import java.net.URI
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import java.util.Date

object OauthProviderFixtures {

    const val ACCESS_TOKEN = "provider-access-token"
    const val APPLE_KEYS_URL = "https://appleid.apple.com/auth/keys"
    const val APPLE_KEYS_PATH = "/auth/keys"
    val SOCIAL_PROVIDERS = listOf(
        SocialProvider.GOOGLE, SocialProvider.KAKAO, SocialProvider.NAVER, SocialProvider.APPLE
    )

    private const val APPLE_ISSUER = "https://appleid.apple.com"
    private const val APPLE_KID = "apple-kid-1"
    private const val TOKEN_LIFETIME_MILLIS = 600_000L
    private val MAPPER = jacksonObjectMapper()
    private val APPLE_KEY: KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val USER_INFO_URLS = mapOf(
        SocialProvider.GOOGLE to "https://www.googleapis.com/oauth2/v2/userinfo",
        SocialProvider.KAKAO to "https://kapi.kakao.com/v2/user/me",
        SocialProvider.NAVER to "https://openapi.naver.com/v1/nid/me"
    )

    fun upstreamUrl(provider: SocialProvider): String = USER_INFO_URLS[provider] ?: APPLE_KEYS_URL

    fun upstreamPath(provider: SocialProvider): String = URI.create(upstreamUrl(provider)).rawPath

    fun loginToken(provider: SocialProvider, socialId: String, email: String?): String =
        if (provider == SocialProvider.APPLE) appleIdToken(socialId, email) else ACCESS_TOKEN

    fun upstreamBody(provider: SocialProvider, socialId: String, email: String): String = when (provider) {
        SocialProvider.GOOGLE -> json(
            mapOf("id" to socialId, "email" to email, "verified_email" to true, "name" to "구글")
        )
        SocialProvider.KAKAO -> json(
            mapOf("id" to socialId.toLong(), "kakao_account" to mapOf("has_email" to true, "email" to email))
        )
        SocialProvider.NAVER -> json(
            mapOf("resultcode" to "00", "message" to "success", "response" to mapOf("id" to socialId, "email" to email))
        )
        else -> appleJwks()
    }

    fun appleIdToken(sub: String, email: String?, kid: String = APPLE_KID): String = Jwts.builder()
        .header().keyId(kid).and()
        .issuer(APPLE_ISSUER)
        .subject(sub)
        .claim("email", email)
        .expiration(Date(System.currentTimeMillis() + TOKEN_LIFETIME_MILLIS))
        .signWith(APPLE_KEY.private)
        .compact()

    fun appleJwks(): String {
        val publicKey = APPLE_KEY.public as RSAPublicKey
        val jwk = mapOf(
            "kty" to "RSA",
            "kid" to APPLE_KID,
            "use" to "sig",
            "alg" to "RS256",
            "n" to unsignedBase64Url(publicKey.modulus),
            "e" to unsignedBase64Url(publicKey.publicExponent)
        )
        return json(mapOf("keys" to listOf(jwk)))
    }

    private fun json(body: Map<String, Any>): String = MAPPER.writeValueAsString(body)

    private fun unsignedBase64Url(value: BigInteger): String {
        val bytes = value.toByteArray()
        val unsigned = if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
        return Base64.getUrlEncoder().withoutPadding().encodeToString(unsigned)
    }
}
