package com.example.mykku.auth.adapter.output.persistence

import com.example.mykku.auth.application.dto.MemberInfoResult
import com.example.mykku.auth.config.JwtProperties
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.util.JwtTestTokens
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.util.Base64
import java.util.Date

@DisplayName("JwtTokenProviderAdapter 단위 테스트")
class JwtTokenProviderAdapterTest {

    private val secret = "unit-test-secret-key-that-is-long-enough-for-hmac-sha256-signing"
    private val adapter = JwtTokenProviderAdapter(JwtProperties(secret = secret))
    private val tokens = JwtTestTokens(JwtProperties(secret = secret))
    private val configuredAdapter = JwtTokenProviderAdapter(
        JwtProperties(secret = secret, accessTokenExpiration = ACCESS_MILLIS, refreshTokenExpiration = REFRESH_MILLIS)
    )
    private val objectMapper = ObjectMapper()

    @Test
    fun `액세스 토큰은 isAccessToken만 참이다`() {
        val token = adapter.generateAccessToken(1L, "user@example.com")

        assertThat(adapter.isAccessToken(token)).isTrue()
        assertThat(adapter.isRefreshToken(token)).isFalse()
    }

    @Test
    fun `리프레시 토큰은 isRefreshToken만 참이다`() {
        val token = adapter.generateRefreshToken(1L)

        assertThat(adapter.isRefreshToken(token)).isTrue()
        assertThat(adapter.isAccessToken(token)).isFalse()
    }

    @Test
    fun `tokenType 클레임이 없는 토큰은 액세스 토큰도 리프레시 토큰도 아니다`() {
        val token = Jwts.builder()
            .subject("1")
            .issuedAt(Date())
            .expiration(Date(System.currentTimeMillis() + 60_000))
            .signWith(Keys.hmacShaKeyFor(secret.toByteArray()))
            .compact()

        assertThat(adapter.validateToken(token)).isTrue()
        assertThat(adapter.isAccessToken(token)).isFalse()
        assertThat(adapter.isRefreshToken(token)).isFalse()
    }

    @Test
    fun `형식이 잘못된 토큰은 검증과 타입 판별 모두 거짓이다`() {
        val token = "not.a.jwt"

        assertThat(adapter.validateToken(token)).isFalse()
        assertThat(adapter.isAccessToken(token)).isFalse()
        assertThat(adapter.isRefreshToken(token)).isFalse()
    }

    @Test
    fun `같은 키에 음수 만료로 만든 액세스·리프레시 토큰은 검증과 타입 판별 모두 거짓이다`() {
        assertThat(adapter.isAccessToken(tokens.access(MEMBER_PK))).isTrue()
        assertThat(adapter.isRefreshToken(tokens.refresh(MEMBER_PK))).isTrue()

        assertRejected(tokens.expiredAccess(MEMBER_PK))
        assertRejected(tokens.expiredRefresh(MEMBER_PK))
    }

    @Test
    fun `다른 secret으로 서명한 액세스·리프레시 토큰은 검증과 타입 판별 모두 거짓이다`() {
        assertRejected(tokens.otherSecretAccess(MEMBER_PK))
        assertRejected(tokens.otherSecretRefresh(MEMBER_PK))
    }

    @Test
    fun `서명은 그대로 두고 payload만 바꾼 토큰은 검증과 타입 판별 모두 거짓이다`() {
        val access = tokens.access(MEMBER_PK)
        val refresh = tokens.refresh(MEMBER_PK)
        assertThat(adapter.isAccessToken(access)).isTrue()
        assertThat(adapter.isRefreshToken(refresh)).isTrue()

        assertRejected(withClaim(access, "sub", OTHER_MEMBER_PK.toString()))
        assertRejected(withClaim(refresh, "tokenType", "access"))
    }

    @Test
    fun `서명부를 바꾼 액세스·리프레시 토큰은 검증과 타입 판별 모두 거짓이다`() {
        val access = tokens.access(MEMBER_PK)
        val refresh = tokens.refresh(MEMBER_PK)
        assertThat(adapter.isAccessToken(access)).isTrue()
        assertThat(adapter.isRefreshToken(refresh)).isTrue()

        assertRejected(withChangedSignature(access))
        assertRejected(withChangedSignature(refresh))
    }

    @Test
    fun `createLoginResult는 설정한 만료값과 회원 정보를 담고 member email만 저장값이 아니라 넘긴 userEmail이다`() {
        val completeMember = member("loginmember", "로그인회원")

        val result = configuredAdapter.createLoginResult(completeMember, LOGIN_EMAIL, false)

        assertThat(result.tokenType).isEqualTo("Bearer")
        assertThat(result.accessTokenExpiresIn).isEqualTo(ACCESS_MILLIS)
        assertThat(result.refreshTokenExpiresIn).isEqualTo(REFRESH_MILLIS)
        assertThat(result.member).isEqualTo(MemberInfoResult("loginmember", LOGIN_EMAIL, "로그인회원", PROFILE_IMAGE))
        assertThat(result.isProfileComplete).isTrue()
        assertThat(result.isExistingUser).isFalse()
    }

    @Test
    fun `createLoginResult는 프로필 미완성 회원이면 isProfileComplete=false이고 isExistingUser는 넘긴 값 그대로다`() {
        val result = adapter.createLoginResult(member(memberId = null, nickname = null), LOGIN_EMAIL, true)

        assertThat(result.isProfileComplete).isFalse()
        assertThat(result.isExistingUser).isTrue()
        assertThat(result.member).isEqualTo(MemberInfoResult(null, LOGIN_EMAIL, null, PROFILE_IMAGE))
    }

    @Test
    fun `createLoginResult의 토큰은 회원 PK를 subject로 한 액세스·리프레시 토큰이고 액세스 토큰 email은 userEmail이다`() {
        val result = adapter.createLoginResult(member("loginmember", "로그인회원"), LOGIN_EMAIL, true)

        assertThat(adapter.isAccessToken(result.accessToken)).isTrue()
        assertThat(adapter.getMemberIdFromToken(result.accessToken)).isEqualTo(MEMBER_PK)
        assertThat(adapter.getEmailFromToken(result.accessToken)).isEqualTo(LOGIN_EMAIL)
        assertThat(adapter.isRefreshToken(result.refreshToken)).isTrue()
        assertThat(adapter.getMemberIdFromToken(result.refreshToken)).isEqualTo(MEMBER_PK)
    }

    private fun assertRejected(token: String) {
        assertThat(adapter.validateToken(token)).isFalse()
        assertThat(adapter.isAccessToken(token)).isFalse()
        assertThat(adapter.isRefreshToken(token)).isFalse()
    }

    private fun withClaim(token: String, name: String, value: String): String {
        val (header, payload, signature) = token.split('.')
        val claims = objectMapper.readTree(Base64.getUrlDecoder().decode(payload)) as ObjectNode
        claims.put(name, value)
        val changedJson = objectMapper.writeValueAsBytes(claims)
        val changedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(changedJson)
        assertThat(changedPayload).isNotEqualTo(payload)
        return "$header.$changedPayload.$signature"
    }

    private fun withChangedSignature(token: String): String {
        val (header, payload, signature) = token.split('.')
        val changedFirst = if (signature.first() == 'A') 'B' else 'A'
        return "$header.$payload.$changedFirst${signature.drop(1)}"
    }

    private fun member(memberId: String?, nickname: String?): Member = Member.reconstitute(
        id = MEMBER_PK,
        memberId = memberId,
        nickname = nickname,
        roleId = null,
        profileImage = PROFILE_IMAGE,
        provider = SocialProvider.GOOGLE,
        socialId = "social-login-member",
        email = STORED_EMAIL,
        password = null,
        emailVerified = true,
        createdAt = CREATED_AT,
        updatedAt = CREATED_AT
    )

    companion object {
        private const val MEMBER_PK = 42L
        private const val OTHER_MEMBER_PK = 43L
        private const val ACCESS_MILLIS = 3_600_000L
        private const val REFRESH_MILLIS = 7_200_000L
        private const val LOGIN_EMAIL = "oauth-login@example.com"
        private const val STORED_EMAIL = "stored@example.com"
        private const val PROFILE_IMAGE = "https://example.com/profile.png"
        private val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
    }
}
