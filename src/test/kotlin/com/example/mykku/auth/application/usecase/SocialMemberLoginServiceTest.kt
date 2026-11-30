package com.example.mykku.auth.application.usecase

import com.example.mykku.auth.application.dto.FindOrCreateResult
import com.example.mykku.auth.application.dto.LoginResult
import com.example.mykku.auth.application.dto.MemberInfoResult
import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.auth.application.port.output.MemberAuthPort
import com.example.mykku.auth.application.port.output.SessionObservationPort
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("SocialMemberLoginService 회원 조회·생성과 LoginResult 조립 단위 테스트")
class SocialMemberLoginServiceTest {

    @Mock
    private lateinit var memberAuthPort: MemberAuthPort

    @Mock
    private lateinit var tokenProvider: TokenProvider

    @Mock
    private lateinit var sessionObservationPort: SessionObservationPort

    @InjectMocks
    private lateinit var service: SocialMemberLoginService

    @Test
    fun `기존 회원은 저장된 이메일이 아니라 이번 제공자 이메일과 isExistingUser true로 조립한다`() {
        val stored = member(email = "stored@example.com")
        val found = FindOrCreateResult(stored, isExistingUser = true)
        whenever(memberAuthPort.findOrCreate(MEMBER_INFO)).thenReturn(found)
        whenever(tokenProvider.createLoginResult(stored, PROVIDER_EMAIL, true)).thenReturn(LOGIN_RESULT)

        val result = service.loginOrSignUp(MEMBER_INFO)

        assertThat(result).isSameAs(LOGIN_RESULT)
    }

    @Test
    fun `신규 회원은 제공자 이메일과 isExistingUser false로 조립한다`() {
        val created = member(email = PROVIDER_EMAIL)
        val found = FindOrCreateResult(created, isExistingUser = false)
        whenever(memberAuthPort.findOrCreate(MEMBER_INFO)).thenReturn(found)
        whenever(tokenProvider.createLoginResult(created, PROVIDER_EMAIL, false)).thenReturn(LOGIN_RESULT)

        assertThat(service.loginOrSignUp(MEMBER_INFO)).isSameAs(LOGIN_RESULT)
    }

    @Test
    fun `회원 조회·생성이 실패하면 토큰을 조립하지 않고 예외를 그대로 전달한다`() {
        val failure = IllegalStateException("duplicate rows")
        whenever(memberAuthPort.findOrCreate(MEMBER_INFO)).thenThrow(failure)

        val thrown = assertThrows<IllegalStateException> { service.loginOrSignUp(MEMBER_INFO) }

        assertThat(thrown).isSameAs(failure)
        verify(tokenProvider, never()).createLoginResult(any(), any(), any())
    }

    private fun member(email: String): Member = Member.reconstitute(
        id = 42L,
        memberId = "member42",
        nickname = "닉네임",
        roleId = null,
        profileImage = "https://cdn.example.com/stored.png",
        provider = SocialProvider.GOOGLE,
        socialId = "google-42",
        email = email,
        password = null,
        emailVerified = true,
        createdAt = LocalDateTime.of(2026, 11, 29, 0, 0),
        updatedAt = LocalDateTime.of(2026, 11, 29, 0, 0)
    )

    private companion object {
        const val PROVIDER_EMAIL = "fresh@gmail.com"
        val MEMBER_INFO = OAuthMemberInfo("", SocialProvider.GOOGLE, "google-42", PROVIDER_EMAIL)
        val LOGIN_RESULT = LoginResult(
            accessToken = "a",
            refreshToken = "r",
            accessTokenExpiresIn = 1L,
            refreshTokenExpiresIn = 2L,
            member = MemberInfoResult("member42", PROVIDER_EMAIL, "닉네임", "https://cdn.example.com/stored.png"),
            isExistingUser = true,
            isProfileComplete = true
        )
    }
}
