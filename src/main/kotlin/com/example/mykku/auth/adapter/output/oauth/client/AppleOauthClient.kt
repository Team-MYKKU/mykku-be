package com.example.mykku.auth.adapter.output.oauth.client

import com.example.mykku.auth.adapter.output.oauth.OauthFailureCause
import com.example.mykku.auth.adapter.output.oauth.audience.OauthAudienceGuard
import com.example.mykku.auth.adapter.output.oauth.dto.AppleUserInfo
import com.example.mykku.auth.config.AppleJwksProperties
import com.example.mykku.auth.exception.AuthException
import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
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
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.util.Base64
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

@Component
class AppleOauthClient(
    private val restClient: RestClient,
    private val objectMapper: ObjectMapper,
    private val audienceGuard: OauthAudienceGuard = OauthAudienceGuard.DISABLED,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val jwksProperties: AppleJwksProperties = AppleJwksProperties()
) : AbstractOauthClient() {

    private val logger = LoggerFactory.getLogger(AppleOauthClient::class.java)
    private val appleKeysUrl = "https://appleid.apple.com/auth/keys"

    private val cachedAppleKeys = ConcurrentHashMap<String, PublicKey>()
    @Volatile
    private var cacheTimestamp: LocalDateTime? = null
    private val cacheTtlMinutes = 60L
    private val jwksFlights = SingleFlight()
    private val retiredKeys = RetiredAppleKeys()

    fun verifyAndGetUserInfo(idToken: String): AppleUserInfo {
        return executeOauthRequest("APPLE", "ID_TOKEN_VERIFY") {
            val kid = headerKid(idToken)
            val claims = verifiedClaims(idToken, kid)
            checkIssuer(claims.issuer)
            audienceGuard.checkAppleAudience(audienceOf(claims))
            checkExpiration(claims.expiration)
            val sub = claims.subject ?: throw AuthException.oauthUserInfoFailed()
            rejectIfRetiredKey(kid)
            AppleUserInfo(sub = sub, email = claims["email"] as? String)
        }
    }

    private fun headerKid(idToken: String): String {
        val tokenParts = idToken.split(".")
        if (tokenParts.size != 3) {
            throw AuthException.oauthInvalidToken()
        }
        return readHeader(tokenParts[0])["kid"]?.jackson2Text() ?: throw AuthException.oauthInvalidToken()
    }

    private fun readHeader(encodedHeader: String): JsonNode = try {
        objectMapper.readTree(String(Base64.getUrlDecoder().decode(encodedHeader)))
    } catch (exception: IllegalArgumentException) {
        throw MalformedJwtException("Apple idToken header is not Base64 URL", exception)
    } catch (exception: JacksonException) {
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
        if (isFreshlyCached(kid, LocalDateTime.now(clock))) {
            return cachedAppleKeys.getValue(kid)
        }
        val arrivedAt = clock.instant()
        val flight = jwksFlights.joinOrStartIf({ mayStartFetch(kid) }) { fetchAndCacheKeys() }
            ?: return cachedAppleKeys[kid] ?: throw refetchThrottled()
        flight.failure()?.let { return afterFailedFlight(flight, it, kid, arrivedAt) }
        return cachedAppleKeys[kid] ?: throw kidNotFound()
    }

    private fun mayStartFetch(kid: String): Boolean {
        val now = LocalDateTime.now(clock)
        if (cachedAppleKeys.containsKey(kid)) {
            return !isWithinTtl(now)
        }
        return !fetchedWithinRefetchInterval(now)
    }

    private fun fetchedWithinRefetchInterval(now: LocalDateTime): Boolean {
        val fetchedAt = cacheTimestamp ?: return false
        if (now.isBefore(fetchedAt)) {
            return false
        }
        return now.isBefore(fetchedAt.plus(jwksProperties.effectiveUnknownKidRefetchInterval()))
    }

    private fun afterFailedFlight(
        flight: SingleFlight.Flight,
        failure: Throwable,
        kid: String,
        arrivedAt: Instant
    ): PublicKey {
        if (flight.leader || !withinRetryGrace(arrivedAt)) {
            throw jwksError(failure)
        }
        return fetchOnOwn(kid)
    }

    private fun withinRetryGrace(arrivedAt: Instant): Boolean =
        Duration.between(arrivedAt, clock.instant()) <= FOLLOWER_RETRY_GRACE

    private fun fetchOnOwn(kid: String): PublicKey {
        try {
            fetchAndCacheKeys()
        } catch (failure: JwksFailure) {
            throw jwksError(failure)
        }
        return cachedAppleKeys[kid] ?: throw kidNotFound()
    }

    private fun isFreshlyCached(kid: String, now: LocalDateTime): Boolean =
        cacheTimestamp != null && cachedAppleKeys.containsKey(kid) && isWithinTtl(now)

    private fun isWithinTtl(now: LocalDateTime): Boolean {
        val fetchedAt = cacheTimestamp ?: return false
        return now.isBefore(fetchedAt.plusMinutes(cacheTtlMinutes))
    }

    private fun fetchAndCacheKeys() {
        val startedAt = LocalDateTime.now(clock)
        val body = fetchJwksBody()
        val published = try {
            // Jackson 3 JsonNode에는 멤버 map(Function)이 있어 Iterable.map을 가린다. 원소를 돌려면 values()를 쓴다.
            objectMapper.readTree(body)["keys"].values().map { cacheKey(it) }
        } catch (exception: Exception) {
            throw JwksFailure(OauthFailureCause.JWKS_PARSE_FAILED, exception)
        }
        cacheTimestamp = startedAt
        retiredKeys.record(published.toSet(), cachedAppleKeys.keys.toSet(), clock.instant())
    }

    private fun fetchJwksBody(): String {
        val body = try {
            restClient.get().uri(appleKeysUrl).retrieve().body(String::class.java)
        } catch (exception: Exception) {
            throw JwksFailure(OauthFailureCause.JWKS_FETCH_FAILED, exception)
        }
        return body ?: throw JwksFailure(OauthFailureCause.JWKS_FETCH_FAILED, null)
    }

    private fun cacheKey(key: JsonNode): String {
        val keyId = key["kid"].jackson2Text()
        val n = key["n"].jackson2Text()
        val e = key["e"].jackson2Text()
        val modulus = BigInteger(1, Base64.getUrlDecoder().decode(n))
        val exponent = BigInteger(1, Base64.getUrlDecoder().decode(e))
        cachedAppleKeys[keyId] = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(modulus, exponent))
        return keyId
    }

    private fun rejectIfRetiredKey(kid: String) {
        val missingSince = retiredKeys.missingSince(kid) ?: return
        val rejectAfter = jwksProperties.effectiveRetiredKeyRejectAfter()
        if (Duration.between(missingSince, clock.instant()) < rejectAfter) {
            return
        }
        logger.warn(RETIRED_KEY_REJECTED, kid, missingSince, rejectAfter)
        throw AuthException.oauthServerError(OauthFailureCause.KID_RETIRED.describe())
    }

    private fun jwksError(problem: Throwable): AuthException {
        val failure = problem as? JwksFailure ?: throw problem
        val error = failure.cause
        val prefix = if (failure.reason == OauthFailureCause.JWKS_FETCH_FAILED) FETCH_FAILED else PROCESS_FAILED
        logger.error("$prefix: ${error?.message ?: EMPTY_BODY} [${failure.reason.tag}]")
        val detail = error?.javaClass?.simpleName ?: EMPTY_BODY
        return AuthException.oauthServerError(failure.reason.describe(detail), error)
    }

    private fun kidNotFound(): AuthException {
        logger.error("$PROCESS_FAILED: idToken kid is not in the Apple JWKS [${OauthFailureCause.KID_NOT_FOUND.tag}]")
        return AuthException.oauthServerError(OauthFailureCause.KID_NOT_FOUND.describe())
    }

    private fun refetchThrottled(): AuthException {
        logger.error("$PROCESS_FAILED: $REFETCH_THROTTLED [${OauthFailureCause.KID_REFETCH_THROTTLED.tag}]")
        return AuthException.oauthServerError(OauthFailureCause.KID_REFETCH_THROTTLED.describe())
    }

    private class JwksFailure(val reason: OauthFailureCause, error: Throwable?) : RuntimeException(error)

    private companion object {
        const val APPLE_ISSUER = "https://appleid.apple.com"
        val FOLLOWER_RETRY_GRACE: Duration = Duration.ofSeconds(2)
        const val FETCH_FAILED = "Failed to fetch Apple public keys"
        const val PROCESS_FAILED = "Error processing Apple public keys"
        const val EMPTY_BODY = "EMPTY_BODY"
        const val REFETCH_THROTTLED = "idToken kid is not cached and the Apple JWKS was fetched " +
            "within the refetch interval"
        const val RETIRED_KEY_REJECTED = "JWKS에서 빠진 지 기준 시간이 지난 Apple 키로 서명된 idToken을 거절했습니다" +
            "(키 유출·위조 의심): kid={}, missingSince={}, rejectAfter={}"
    }
}

/** Jackson 2 `asText()`와 같은 결과: 컨테이너는 "", null 노드는 "null", 나머지는 값 문자열이다. */
private fun JsonNode.jackson2Text(): String = when {
    isContainer -> ""
    isNull -> "null"
    else -> asString()
}
