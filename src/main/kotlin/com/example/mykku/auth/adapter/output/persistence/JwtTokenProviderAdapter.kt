package com.example.mykku.auth.adapter.output.persistence

import com.example.mykku.auth.application.dto.LoginResult
import com.example.mykku.auth.application.dto.MemberInfoResult
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.auth.config.JwtProperties
import com.example.mykku.member.domain.entity.Member
import io.jsonwebtoken.Claims
import io.jsonwebtoken.JwtParser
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
        private val CLOCK_SKEW: Duration = Duration.ofMinutes(5)
    }

    private class PreviousVerifier(val parser: JwtParser, val acceptUntil: Instant)

    private val logger = LoggerFactory.getLogger(JwtTokenProviderAdapter::class.java)
    private val secretKey = Keys.hmacShaKeyFor(jwtProperties.secret.toByteArray())
    private val parser: JwtParser = parserFor(secretKey)
    private val previousVerifiers: List<PreviousVerifier> = previousVerifiers()

    // 키마다 유예 끝을 고정한다. 정상 토큰은 그 키로 마지막에 발급된 것도 유예 끝 1일 전에 만료된다.
    // 그래서 유예 끝은 그 키가 새어 나갔을 때 위조 토큰을 받는 기간의 상한이다
    private fun previousVerifiers(): List<PreviousVerifier> {
        val longestTtl = maxOf(jwtProperties.accessTokenExpiration, jwtProperties.refreshTokenExpiration)
        val latestAllowed = clock.instant().plus(CLOCK_SKEW)
        return jwtProperties.previousKeys.mapIndexed { index, previous ->
            val key = Keys.hmacShaKeyFor(previous.secret.toByteArray())
            // hmacShaKeyFor는 키 길이로 HmacSHA256·384·512를 고른다. 서명 alg도 이 값을 따른다
            check(key.algorithm == secretKey.algorithm) {
                "jwt.previous-keys[$index]의 서명 알고리즘이 jwt.secret과 다릅니다. 같은 HS 길이 구간의 키만 씁니다"
            }
            check(!previous.retiredAt.isAfter(latestAllowed)) {
                "jwt.previous-keys[$index].retired-at이 미래입니다(${previous.retiredAt}). " +
                    "새 secret으로 서명을 시작한 시각을 넣습니다"
            }
            PreviousVerifier(parserFor(key), previous.retiredAt.plusMillis(longestTtl).plus(GRACE_MARGIN))
        }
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
            member = toMemberInfoResult(member, userEmail),
            isExistingUser = isExistingUser,
            isProfileComplete = member.isProfileComplete
        )
    }

    private fun toMemberInfoResult(member: Member, userEmail: String): MemberInfoResult {
        return MemberInfoResult(
            memberId = member.memberId,
            email = userEmail,
            nickname = member.nickname,
            profileImage = member.profileImage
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

    // 새 키 서명 검증이 실패했을 때만, 유예가 남은 이전 키로 다시 검증한다.
    // 만료·형식 오류는 다시 검증하지 않는다
    private fun parseToken(token: String): Claims {
        try {
            return parser.parseSignedClaims(token).payload
        } catch (e: SignatureException) {
            if (previousVerifiers.isEmpty()) {
                throw e
            }
            return parseWithPreviousKeys(token, e)
        }
    }

    private fun parseWithPreviousKeys(token: String, e: SignatureException): Claims {
        val now = clock.instant()
        for (previous in previousVerifiers) {
            if (!now.isBefore(previous.acceptUntil)) {
                continue
            }
            try {
                return previous.parser.parseSignedClaims(token).payload
            } catch (ignored: SignatureException) {
                // 다음 이전 키로 본다
            }
        }
        throw e
    }

    private fun parserFor(key: SecretKey): JwtParser = Jwts.parser().verifyWith(key).build()
}
