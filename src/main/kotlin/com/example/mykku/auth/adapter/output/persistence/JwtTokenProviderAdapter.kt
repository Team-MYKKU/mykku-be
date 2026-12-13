package com.example.mykku.auth.adapter.output.persistence

import com.example.mykku.auth.application.dto.LoginResult
import com.example.mykku.auth.application.dto.MemberInfoResult
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.auth.config.JwtProperties
import com.example.mykku.member.domain.entity.Member
import io.jsonwebtoken.Claims
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import io.jsonwebtoken.security.SignatureException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Date
import javax.crypto.SecretKey

@Component
class JwtTokenProviderAdapter(
    val jwtProperties: JwtProperties,
    // 키 교체 유예 판정에만 쓴다. 토큰 발급 시각은 지금처럼 Date()다
    private val clock: Clock = Clock.systemUTC()
) : TokenProvider {

    companion object {
        private const val TOKEN_TYPE_CLAIM = "tokenType"
        private const val ACCESS_TOKEN_TYPE = "access"
        private const val REFRESH_TOKEN_TYPE = "refresh"
        private val GRACE_MARGIN: Duration = Duration.ofDays(1)
    }

    private val logger = LoggerFactory.getLogger(JwtTokenProviderAdapter::class.java)
    private val secretKey = Keys.hmacShaKeyFor(jwtProperties.secret.toByteArray())
    private val previousKeys: List<SecretKey> = jwtProperties.previousSecrets
        .map { Keys.hmacShaKeyFor(it.toByteArray()) }
    private val graceEndsAt: Instant? = graceEnd()

    // 유예 끝 = 새 키 서명 시작 + access·refresh 만료 중 큰 값 + 1일
    private fun graceEnd(): Instant? {
        if (previousKeys.isEmpty()) {
            return null
        }
        val rotatedAt = checkNotNull(jwtProperties.rotatedAt) {
            "jwt.previous-secrets를 쓰려면 jwt.rotated-at(새 secret으로 서명을 시작한 시각)이 필요합니다"
        }
        // hmacShaKeyFor는 키 길이로 HmacSHA256·384·512를 고른다. 서명 alg도 이 값을 따른다
        previousKeys.forEachIndexed { index, key ->
            check(key.algorithm == secretKey.algorithm) {
                "jwt.previous-secrets[$index]의 서명 알고리즘이 jwt.secret과 다릅니다. 같은 HS 길이 구간의 키만 씁니다"
            }
        }
        val longestTtl = maxOf(jwtProperties.accessTokenExpiration, jwtProperties.refreshTokenExpiration)
        return rotatedAt.plusMillis(longestTtl).plus(GRACE_MARGIN)
    }

    override fun generateAccessToken(memberId: Long, email: String): String {
        val now = Date()
        val expiryDate = Date(now.time + jwtProperties.accessTokenExpiration)

        return Jwts.builder()
            .subject(memberId.toString())
            .claim("email", email)
            .claim(TOKEN_TYPE_CLAIM, ACCESS_TOKEN_TYPE)
            .issuedAt(now)
            .expiration(expiryDate)
            .signWith(secretKey)
            .compact()
    }

    override fun generateRefreshToken(memberId: Long): String {
        val now = Date()
        val expiryDate = Date(now.time + jwtProperties.refreshTokenExpiration)

        return Jwts.builder()
            .subject(memberId.toString())
            .claim(TOKEN_TYPE_CLAIM, REFRESH_TOKEN_TYPE)
            .issuedAt(now)
            .expiration(expiryDate)
            .signWith(secretKey)
            .compact()
    }

    override fun createLoginResult(member: Member, userEmail: String, isExistingUser: Boolean): LoginResult {
        val accessToken = generateAccessToken(member.id.value, userEmail)
        val refreshToken = generateRefreshToken(member.id.value)

        return LoginResult(
            accessToken = accessToken,
            refreshToken = refreshToken,
            accessTokenExpiresIn = jwtProperties.accessTokenExpiration,
            refreshTokenExpiresIn = jwtProperties.refreshTokenExpiration,
            member = MemberInfoResult(
                memberId = member.memberId,
                email = userEmail,
                nickname = member.nickname,
                profileImage = member.profileImage
            ),
            isExistingUser = isExistingUser,
            isProfileComplete = member.isProfileComplete
        )
    }

    override fun validateToken(token: String): Boolean {
        return try {
            parseToken(token)
            true
        } catch (e: Exception) {
            logger.debug("Token validation failed", e)
            false
        }
    }

    override fun getMemberIdFromToken(token: String): Long {
        val claims = parseToken(token)
        return claims.subject.toLong()
    }

    override fun getEmailFromToken(token: String): String {
        val claims = parseToken(token)
        return claims.get("email", String::class.java)
    }

    override fun isAccessToken(token: String): Boolean {
        return hasTokenType(token, ACCESS_TOKEN_TYPE)
    }

    override fun isRefreshToken(token: String): Boolean {
        return hasTokenType(token, REFRESH_TOKEN_TYPE)
    }

    private fun hasTokenType(token: String, tokenType: String): Boolean {
        return try {
            getTokenType(token) == tokenType
        } catch (e: Exception) {
            false
        }
    }

    override fun getAccessTokenExpiration(): Long {
        return jwtProperties.accessTokenExpiration
    }

    override fun getRefreshTokenExpiration(): Long {
        return jwtProperties.refreshTokenExpiration
    }

    private fun getTokenType(token: String): String? {
        val claims = parseToken(token)
        return claims.get(TOKEN_TYPE_CLAIM, String::class.java)
    }

    // 새 키 서명 검증이 실패했고 유예 기간 안일 때만 이전 키로 다시 검증한다.
    // 만료·형식 오류는 다시 검증하지 않는다
    private fun parseToken(token: String): Claims {
        try {
            return parseWith(secretKey, token)
        } catch (e: SignatureException) {
            val graceEnd = graceEndsAt ?: throw e
            if (!clock.instant().isBefore(graceEnd)) {
                throw e
            }
            for (key in previousKeys) {
                try {
                    return parseWith(key, token)
                } catch (ignored: SignatureException) {
                    // 다음 이전 키로 본다
                }
            }
            throw e
        }
    }

    private fun parseWith(key: SecretKey, token: String): Claims {
        return Jwts.parser()
            .verifyWith(key)
            .build()
            .parseSignedClaims(token)
            .payload
    }
}
