package com.example.mykku.auth.adapter.output.oauth.client

import com.example.mykku.auth.adapter.output.oauth.OauthFailureCause
import com.example.mykku.auth.adapter.output.oauth.audience.OauthAudienceGuard
import com.example.mykku.auth.adapter.output.oauth.dto.AppleUserInfo
import com.example.mykku.auth.exception.AuthException
import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.jsonwebtoken.Claims
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.MalformedJwtException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import java.math.BigInteger
import java.security.KeyFactory
import java.security.PublicKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.RSAPublicKeySpec
import java.time.LocalDateTime
import java.util.Base64
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

@Component
class AppleOauthClient(
    private val restClient: RestClient,
    private val objectMapper: ObjectMapper,
    private val audienceGuard: OauthAudienceGuard = OauthAudienceGuard.DISABLED
) : AbstractOauthClient() {

    private val logger = LoggerFactory.getLogger(AppleOauthClient::class.java)
    private val appleKeysUrl = "https://appleid.apple.com/auth/keys"

    private val cachedAppleKeys = ConcurrentHashMap<String, PublicKey>()
    private var cacheTimestamp: LocalDateTime? = null
    private val cacheTtlMinutes = 60L

    fun verifyAndGetUserInfo(idToken: String): AppleUserInfo {
        return executeOauthRequest("APPLE", "ID_TOKEN_VERIFY") {
            val claims = verifiedClaims(idToken, headerKid(idToken))
            checkIssuer(claims.issuer)
            audienceGuard.checkAppleAudience(audienceOf(claims))
            checkExpiration(claims.expiration)
            val sub = claims.subject ?: throw AuthException.oauthUserInfoFailed()
            AppleUserInfo(sub = sub, email = claims["email"] as? String)
        }
    }

    private fun headerKid(idToken: String): String {
        val tokenParts = idToken.split(".")
        if (tokenParts.size != 3) {
            throw AuthException.oauthInvalidToken()
        }
        return readHeader(tokenParts[0])["kid"]?.asText() ?: throw AuthException.oauthInvalidToken()
    }

    private fun readHeader(encodedHeader: String): JsonNode = try {
        objectMapper.readTree(String(Base64.getUrlDecoder().decode(encodedHeader)))
    } catch (exception: IllegalArgumentException) {
        throw MalformedJwtException("Apple idToken header is not Base64 URL", exception)
    } catch (exception: JsonProcessingException) {
        throw MalformedJwtException("Apple idToken header is not JSON", exception)
    }

    private fun verifiedClaims(idToken: String, kid: String): Claims = Jwts.parser()
        .verifyWith(getApplePublicKey(kid) as RSAPublicKey)
        .build()
        .parseSignedClaims(idToken)
        .payload

    private fun checkIssuer(issuer: String?) {
        if (issuer != APPLE_ISSUER) {
            throw AuthException.oauthInvalidToken()
        }
    }

    private fun checkExpiration(expiration: Date?) {
        if (expiration == null) {
            throw AuthException.oauthUserInfoFailed(OauthFailureCause.TOKEN_NO_EXP.describe())
        }
        if (expiration.before(Date())) {
            throw AuthException.oauthInvalidToken()
        }
    }

    private fun audienceOf(claims: Claims): Collection<String>? = try {
        claims.audience
    } catch (exception: RuntimeException) {
        null
    }

    private fun getApplePublicKey(kid: String): PublicKey {
        val now = LocalDateTime.now()
        if (isFreshlyCached(kid, now)) {
            return cachedAppleKeys.getValue(kid)
        }
        try {
            fetchAndCacheKeys(now)
        } catch (failure: JwksFailure) {
            throw jwksError(failure)
        }
        return cachedAppleKeys[kid] ?: throw kidNotFound()
    }

    private fun isFreshlyCached(kid: String, now: LocalDateTime): Boolean {
        val fetchedAt = cacheTimestamp ?: return false
        return cachedAppleKeys.containsKey(kid) && now.isBefore(fetchedAt.plusMinutes(cacheTtlMinutes))
    }

    private fun fetchAndCacheKeys(now: LocalDateTime) {
        val body = fetchJwksBody()
        try {
            objectMapper.readTree(body)["keys"].forEach { cacheKey(it) }
        } catch (exception: Exception) {
            throw JwksFailure(OauthFailureCause.JWKS_PARSE_FAILED, exception)
        }
        cacheTimestamp = now
    }

    private fun fetchJwksBody(): String {
        val body = try {
            restClient.get().uri(appleKeysUrl).retrieve().body(String::class.java)
        } catch (exception: Exception) {
            throw JwksFailure(OauthFailureCause.JWKS_FETCH_FAILED, exception)
        }
        return body ?: throw JwksFailure(OauthFailureCause.JWKS_FETCH_FAILED, null)
    }

    private fun cacheKey(key: JsonNode) {
        val keyId = key["kid"].asText()
        val n = key["n"].asText()
        val e = key["e"].asText()
        val modulus = BigInteger(1, Base64.getUrlDecoder().decode(n))
        val exponent = BigInteger(1, Base64.getUrlDecoder().decode(e))
        cachedAppleKeys[keyId] = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(modulus, exponent))
    }

    private fun jwksError(failure: JwksFailure): AuthException {
        val error = failure.cause
        val prefix = if (failure.reason == OauthFailureCause.JWKS_FETCH_FAILED) FETCH_FAILED else PROCESS_FAILED
        logger.error("$prefix: ${error?.message ?: EMPTY_BODY} [${failure.reason.tag}]")
        return AuthException.oauthServerError(failure.reason.describe(error?.javaClass?.simpleName ?: EMPTY_BODY), error)
    }

    private fun kidNotFound(): AuthException {
        logger.error("$PROCESS_FAILED: idToken kid is not in the Apple JWKS [${OauthFailureCause.KID_NOT_FOUND.tag}]")
        return AuthException.oauthServerError(OauthFailureCause.KID_NOT_FOUND.describe())
    }

    private class JwksFailure(val reason: OauthFailureCause, error: Throwable?) : RuntimeException(error)

    private companion object {
        const val APPLE_ISSUER = "https://appleid.apple.com"
        const val FETCH_FAILED = "Failed to fetch Apple public keys"
        const val PROCESS_FAILED = "Error processing Apple public keys"
        const val EMPTY_BODY = "EMPTY_BODY"
    }
}
