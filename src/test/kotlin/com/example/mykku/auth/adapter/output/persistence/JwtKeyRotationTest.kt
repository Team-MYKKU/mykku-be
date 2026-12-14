package com.example.mykku.auth.adapter.output.persistence

import com.example.mykku.auth.adapter.input.web.MemberArgumentResolver
import com.example.mykku.auth.application.dto.RefreshTokenCommand
import com.example.mykku.auth.application.port.output.MemberAuthPort
import com.example.mykku.auth.application.port.output.SessionObservationPort
import com.example.mykku.auth.application.usecase.AuthenticateMemberUseCaseImpl
import com.example.mykku.auth.application.usecase.RefreshTokenUseCaseImpl
import com.example.mykku.auth.config.CurrentMember
import com.example.mykku.auth.config.JwtProperties
import com.example.mykku.auth.config.JwtProperties.PreviousKey
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.util.JwtTestTokens
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource
import org.springframework.core.MethodParameter
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.web.context.request.ServletWebRequest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.Base64
import java.util.Date

@DisplayName("JWT 키 교체 유예(D10 J2) - 이전 키가 없으면 지금과 같고, 유예 중에만 이전 키 서명을 받는다")
class JwtKeyRotationTest {

    @Test
    fun `이전 키를 두지 않으면 다른 키로 서명한 토큰을 지금처럼 거부한다`() {
        val adapter = JwtTokenProviderAdapter(JwtProperties(secret = NEW_SECRET), clockAt(ROTATED_AT))

        assertRejected(adapter, signedBy(OLD_SECRET, ACCESS))
        assertRejected(adapter, signedBy(OLD_SECRET, REFRESH))
    }

    @Test
    fun `유예 중에는 이전 키로 서명한 액세스·리프레시 토큰을 받고 클레임을 그대로 읽는다`() {
        val adapter = rotatedAdapter(clockAt(ROTATED_AT.plus(Duration.ofDays(3))))
        val access = signedBy(OLD_SECRET, ACCESS)
        val refresh = signedBy(OLD_SECRET, REFRESH)

        assertThat(adapter.validateToken(access)).isTrue()
        assertThat(adapter.isAccessToken(access)).isTrue()
        assertThat(adapter.isRefreshToken(access)).isFalse()
        assertThat(adapter.getMemberIdFromToken(access)).isEqualTo(MEMBER_PK)
        assertThat(JwtTestTokens.emailClaimOf(access)).isEqualTo(EMAIL)
        assertThat(adapter.validateToken(refresh)).isTrue()
        assertThat(adapter.isRefreshToken(refresh)).isTrue()
        assertThat(adapter.isAccessToken(refresh)).isFalse()
    }

    @Test
    fun `이전 키가 여러 개면 키마다 자기 retired-at 기준 유예 안에서만 받는다`() {
        val olderRetiredAt = ROTATED_AT.minus(Duration.ofDays(10))
        val olderGraceEnd = olderRetiredAt.plusMillis(REFRESH_MILLIS).plus(Duration.ofDays(1))
        val properties = JwtProperties(
            secret = NEW_SECRET,
            accessTokenExpiration = ACCESS_MILLIS,
            refreshTokenExpiration = REFRESH_MILLIS,
            previousKeys = listOf(PreviousKey(OLDER_SECRET, olderRetiredAt), PreviousKey(OLD_SECRET, ROTATED_AT))
        )
        val older = signedBy(OLDER_SECRET, ACCESS, expiresInMillis = Duration.ofDays(400).toMillis())
        val old = signedBy(OLD_SECRET, ACCESS, expiresInMillis = Duration.ofDays(400).toMillis())

        val beforeOlderEnd = JwtTokenProviderAdapter(properties, clockAt(olderGraceEnd.minusMillis(1)))
        assertThat(beforeOlderEnd.isAccessToken(older)).isTrue()
        assertThat(beforeOlderEnd.isAccessToken(old)).isTrue()

        val afterOlderEnd = JwtTokenProviderAdapter(properties, clockAt(olderGraceEnd))
        assertRejected(afterOlderEnd, older)
        assertThat(afterOlderEnd.isAccessToken(old)).isTrue()
    }

    @Test
    fun `유예 중이라도 만료된 이전 키 토큰과 목록에 없는 키 토큰은 거부한다`() {
        val adapter = rotatedAdapter(clockAt(ROTATED_AT))

        assertRejected(adapter, signedBy(OLD_SECRET, ACCESS, expiresInMillis = -60_000))
        assertRejected(adapter, signedBy(OLD_SECRET, REFRESH, expiresInMillis = -60_000))
        assertRejected(adapter, signedBy(UNKNOWN_SECRET, ACCESS))
    }

    @Test
    fun `유예 중이라도 새 키로 서명한 만료 토큰을 이전 키로 다시 보지 않는다`() {
        val adapter = rotatedAdapter(clockAt(ROTATED_AT))

        assertRejected(adapter, signedBy(NEW_SECRET, ACCESS, expiresInMillis = -60_000))
    }

    @Test
    fun `유예 중이라도 이전 키 서명에 payload만 바꾼 토큰은 거부한다`() {
        val adapter = rotatedAdapter(clockAt(ROTATED_AT))
        val token = signedBy(OLD_SECRET, ACCESS)
        val parts = token.split(".")
        val payload = String(Base64.getUrlDecoder().decode(parts[1]))
            .replace("\"sub\":\"$MEMBER_PK\"", "\"sub\":\"43\"")
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray())
        val tampered = listOf(parts[0], encoded, parts[2]).joinToString(".")

        assertRejected(adapter, tampered)
    }

    @Test
    fun `유예 끝은 새 키 서명 시작에 액세스·리프레시 만료 중 큰 값과 1일을 더한 시각이고 그때부터 거부한다`() {
        val graceEnd = ROTATED_AT.plusMillis(REFRESH_MILLIS).plus(Duration.ofDays(1))
        val access = signedBy(OLD_SECRET, ACCESS, expiresInMillis = Duration.ofDays(400).toMillis())

        assertThat(rotatedAdapter(clockAt(graceEnd.minusMillis(1))).validateToken(access)).isTrue()
        assertRejected(rotatedAdapter(clockAt(graceEnd)), access)
        assertRejected(rotatedAdapter(clockAt(graceEnd.plus(Duration.ofDays(30)))), access)
    }

    @Test
    fun `유예 중에도 새로 발급하는 액세스·리프레시 토큰은 새 키로만 서명하고 alg는 지금과 같다`() {
        val adapter = rotatedAdapter(clockAt(ROTATED_AT))
        val before = JwtTokenProviderAdapter(JwtProperties(secret = NEW_SECRET))

        val issued = listOf(adapter.generateAccessToken(MEMBER_PK, EMAIL), adapter.generateRefreshToken(MEMBER_PK))
        issued.forEach { token ->
            assertThat(verifies(NEW_SECRET, token)).isTrue()
            assertThat(verifies(OLD_SECRET, token)).isFalse()
            assertThat(headerOf(token)).isEqualTo(headerOf(before.generateAccessToken(MEMBER_PK, EMAIL)))
        }
    }

    @Test
    fun `유예 뒤 이전 키 토큰은 필수 인증 AU201, 선택 인증 비로그인, 토큰 갱신 AU202로 다른 키 토큰과 같게 처리한다`() {
        val adapter = rotatedAdapter(clockAt(ROTATED_AT.plus(Duration.ofDays(400))))
        val resolver = MemberArgumentResolver(AuthenticateMemberUseCaseImpl(adapter, mock<MemberAuthPort>()))
        val access = signedBy(OLD_SECRET, ACCESS)

        assertThatThrownBy { resolve(resolver, access, required = true) }
            .isInstanceOfSatisfying(AuthException::class.java) {
                assertThat(it.errorCode).isEqualTo(AuthErrorCode.UNAUTHORIZED)
            }
        assertThat(resolve(resolver, access, required = false)).isNull()

        val refreshUseCase = RefreshTokenUseCaseImpl(adapter, mock<MemberAuthPort>(), mock<SessionObservationPort>())
        assertThatThrownBy { refreshUseCase.refresh(RefreshTokenCommand(signedBy(OLD_SECRET, REFRESH))) }
            .isInstanceOfSatisfying(AuthException::class.java) {
                assertThat(it.errorCode).isEqualTo(AuthErrorCode.INVALID_TOKEN)
            }
    }

    @Test
    fun `이전 키의 retired-at이 지금보다 5분 넘게 미래면 기동에 실패한다`() {
        val now = ROTATED_AT
        val properties = { retiredAt: Instant ->
            JwtProperties(secret = NEW_SECRET, previousKeys = listOf(PreviousKey(OLD_SECRET, retiredAt)))
        }

        JwtTokenProviderAdapter(properties(now.plus(Duration.ofMinutes(5))), clockAt(now))
        assertThatThrownBy {
            JwtTokenProviderAdapter(properties(now.plus(Duration.ofMinutes(5)).plusSeconds(1)), clockAt(now))
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("jwt.previous-keys[0].retired-at")
    }

    @Test
    fun `이전 키의 HS 길이 구간이 새 키와 다르면 기동에 실패한다`() {
        assertThatThrownBy {
            JwtTokenProviderAdapter(
                JwtProperties(secret = NEW_SECRET, previousKeys = listOf(PreviousKey("x".repeat(64), ROTATED_AT))),
                clockAt(ROTATED_AT)
            )
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("jwt.previous-keys[0]")
    }

    @Test
    fun `설정은 jwt previous-keys 목록의 secret과 retired-at ISO 시각으로 묶이고 없으면 빈 목록이다`() {
        val bound = Binder(
            MapConfigurationPropertySource(
                mapOf(
                    "jwt.secret" to NEW_SECRET,
                    "jwt.previous-keys[0].secret" to OLD_SECRET,
                    "jwt.previous-keys[0].retired-at" to "2026-12-01T00:00:00Z",
                    "jwt.previous-keys[1].secret" to OLDER_SECRET,
                    "jwt.previous-keys[1].retired-at" to "2026-11-01T00:00:00Z"
                )
            )
        ).bind("jwt", JwtProperties::class.java).get()
        val defaults = Binder(MapConfigurationPropertySource(mapOf("jwt.secret" to NEW_SECRET)))
            .bind("jwt", JwtProperties::class.java).get()

        assertThat(bound.previousKeys).containsExactly(
            PreviousKey(OLD_SECRET, ROTATED_AT),
            PreviousKey(OLDER_SECRET, Instant.parse("2026-11-01T00:00:00Z"))
        )
        assertThat(defaults.previousKeys).isEmpty()
    }

    @Test
    fun `retired-at이 빠진 이전 키 설정은 묶이지 않아 기동에 실패한다`() {
        val binder = Binder(
            MapConfigurationPropertySource(
                mapOf("jwt.secret" to NEW_SECRET, "jwt.previous-keys[0].secret" to OLD_SECRET)
            )
        )

        assertThatThrownBy { binder.bind("jwt", JwtProperties::class.java) }
            .isInstanceOf(org.springframework.boot.context.properties.bind.BindException::class.java)
    }

    private fun rotatedAdapter(clock: Clock) = JwtTokenProviderAdapter(
        JwtProperties(
            secret = NEW_SECRET,
            accessTokenExpiration = ACCESS_MILLIS,
            refreshTokenExpiration = REFRESH_MILLIS,
            previousKeys = listOf(PreviousKey(OLD_SECRET, ROTATED_AT))
        ),
        clock
    )

    private fun signedBy(secret: String, type: String, expiresInMillis: Long = 600_000): String {
        val now = Date()
        val builder = Jwts.builder()
            .subject(MEMBER_PK.toString())
            .claim("tokenType", type)
            .issuedAt(now)
            .expiration(Date(now.time + expiresInMillis))
        if (type == ACCESS) {
            builder.claim("email", EMAIL)
        }
        return builder.signWith(Keys.hmacShaKeyFor(secret.toByteArray())).compact()
    }

    private fun verifies(secret: String, token: String): Boolean = runCatching {
        Jwts.parser().verifyWith(Keys.hmacShaKeyFor(secret.toByteArray())).build().parseSignedClaims(token)
    }.isSuccess

    private fun headerOf(token: String): String = String(Base64.getUrlDecoder().decode(token.substringBefore(".")))

    private fun assertRejected(adapter: JwtTokenProviderAdapter, token: String) {
        assertThat(adapter.validateToken(token)).isFalse()
        assertThat(adapter.isAccessToken(token)).isFalse()
        assertThat(adapter.isRefreshToken(token)).isFalse()
    }

    private fun resolve(resolver: MemberArgumentResolver, token: String, required: Boolean): Any? {
        val method = Handlers::class.java.getMethod(if (required) "required" else "optional", Member::class.java)
        val request = MockHttpServletRequest().apply { addHeader("Authorization", "Bearer $token") }
        return resolver.resolveArgument(MethodParameter(method, 0), null, ServletWebRequest(request), null)
    }

    @Suppress("unused", "UNUSED_PARAMETER")
    class Handlers {
        fun required(@CurrentMember member: Member) = Unit
        fun optional(@CurrentMember(required = false) member: Member?) = Unit
    }

    private fun clockAt(instant: Instant): Clock = Clock.fixed(instant, ZoneOffset.UTC)

    private companion object {
        const val NEW_SECRET = "new-unit-test-secret-key-that-is-long-enough-for-hs256"
        const val OLD_SECRET = "old-unit-test-secret-key-that-is-long-enough-for-hs256"
        const val OLDER_SECRET = "older-unit-test-secret-key-that-is-long-enough-hs256"
        const val UNKNOWN_SECRET = "unknown-unit-test-secret-key-long-enough-for-hs256"
        const val ACCESS = "access"
        const val REFRESH = "refresh"
        const val MEMBER_PK = 42L
        const val EMAIL = "rotation@example.com"
        const val ACCESS_MILLIS = 3_600_000L
        const val REFRESH_MILLIS = 1_209_600_000L
        val ROTATED_AT: Instant = Instant.parse("2026-12-01T00:00:00Z")
    }
}
