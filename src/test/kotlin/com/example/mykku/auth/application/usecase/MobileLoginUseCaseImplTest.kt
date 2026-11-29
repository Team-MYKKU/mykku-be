package com.example.mykku.auth.application.usecase

import com.example.mykku.auth.application.dto.LoginResult
import com.example.mykku.auth.application.dto.MemberInfoResult
import com.example.mykku.auth.application.dto.MobileLoginCommand
import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.auth.application.port.output.OAuthMemberInfoPort
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@DisplayName("MobileLoginUseCaseImpl 오케스트레이션 단위 테스트")
class MobileLoginUseCaseImplTest {

    @Mock
    private lateinit var socialMemberLoginService: SocialMemberLoginService

    private val google = FakeMemberInfoPort(SocialProvider.GOOGLE)
    private val apple = FakeMemberInfoPort(SocialProvider.APPLE)

    @Test
    fun `제공자를 고른 뒤 accessToken으로 회원 정보를 받아 회원 조회·생성과 토큰 조립에 넘기고 그 결과를 돌려준다`() {
        whenever(socialMemberLoginService.loginOrSignUp(google.memberInfo)).thenReturn(LOGIN_RESULT)

        val result = useCase().login(MobileLoginCommand(SocialProvider.GOOGLE, "access", "id"))

        assertThat(result).isSameAs(LOGIN_RESULT)
        assertThat(google.tokens).containsExactly("access")
        assertThat(apple.tokens).isEmpty()
    }

    @Test
    fun `Apple은 accessToken이 아니라 idToken으로 회원 정보를 받는다`() {
        whenever(socialMemberLoginService.loginOrSignUp(apple.memberInfo)).thenReturn(LOGIN_RESULT)

        useCase().login(MobileLoginCommand(SocialProvider.APPLE, "access", "id"))

        assertThat(apple.tokens).containsExactly("id")
        assertThat(google.tokens).isEmpty()
    }

    @Test
    fun `지원하는 포트가 없는 제공자는 AU101이고 외부 검증과 회원 조회·생성을 하지 않는다`() {
        val exception = assertThrows<AuthException> {
            useCase().login(MobileLoginCommand(SocialProvider.KAKAO, "access", null))
        }

        assertThat(exception.errorCode).isEqualTo(AuthErrorCode.OAUTH_USER_INFO_FAILED)
        assertNoLogin()
    }

    @Test
    fun `포트가 있어도 제공자에 맞는 토큰이 없으면 AU203이고 외부 검증과 회원 조회·생성을 하지 않는다`() {
        val exception = assertThrows<AuthException> {
            useCase().login(MobileLoginCommand(SocialProvider.APPLE, "access", null))
        }

        assertThat(exception.errorCode).isEqualTo(AuthErrorCode.OAUTH_INVALID_TOKEN)
        assertNoLogin()
    }

    @Test
    fun `외부 검증이 던진 AuthException은 코드를 바꾸지 않고 전달하고 회원 조회·생성을 하지 않는다`() {
        google.failure = AuthException.oauthAccessDenied()

        val exception = assertThrows<AuthException> {
            useCase().login(MobileLoginCommand(SocialProvider.GOOGLE, "access", null))
        }

        assertThat(exception.errorCode).isEqualTo(AuthErrorCode.OAUTH_ACCESS_DENIED)
        verify(socialMemberLoginService, never()).loginOrSignUp(any())
    }

    private fun useCase(): MobileLoginUseCaseImpl =
        MobileLoginUseCaseImpl(listOf(google, apple), socialMemberLoginService)

    private fun assertNoLogin() {
        assertThat(google.tokens + apple.tokens).isEmpty()
        verify(socialMemberLoginService, never()).loginOrSignUp(any())
    }

    private class FakeMemberInfoPort(private val provider: SocialProvider) : OAuthMemberInfoPort {

        val memberInfo = OAuthMemberInfo("", provider, "${provider.name}-social", "${provider.name}@example.com")
        val tokens = mutableListOf<String>()
        var failure: AuthException? = null

        override fun supports(provider: SocialProvider): Boolean = provider == this.provider

        override fun fetchMemberInfo(token: String): OAuthMemberInfo {
            tokens.add(token)
            failure?.let { throw it }
            return memberInfo
        }
    }

    private companion object {
        val LOGIN_RESULT = LoginResult(
            accessToken = "a",
            refreshToken = "r",
            accessTokenExpiresIn = 1L,
            refreshTokenExpiresIn = 2L,
            member = MemberInfoResult(null, "e@example.com", null, ""),
            isExistingUser = false,
            isProfileComplete = false
        )
    }
}
