package com.example.mykku.auth.adapter.input.web.dto

import com.example.mykku.auth.application.dto.MobileLoginCommand
import com.example.mykku.auth.application.dto.RefreshTokenCommand
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.member.domain.vo.SocialProvider
import jakarta.validation.constraints.NotBlank

data class MobileLoginRequest(
    val provider: SocialProvider,
    val accessToken: String?,
    val idToken: String? = null
) {
    init {
        when (provider) {
            SocialProvider.GOOGLE, SocialProvider.KAKAO, SocialProvider.NAVER -> {
                require(!accessToken.isNullOrBlank()) {
                    "${provider.name} 로그인 시 accessToken은 필수입니다"
                }
            }
            SocialProvider.APPLE -> {
                require(!idToken.isNullOrBlank()) {
                    "Apple 로그인 시 idToken은 필수입니다"
                }
            }
            SocialProvider.EMAIL -> {
                throw AuthException.mobileLoginNotSupported()
            }
        }
    }

    fun toCommand(): MobileLoginCommand {
        // init이 제공자에 맞는 토큰이 비어 있지 않음을 확인했다. EMAIL은 init에서 AU102로 끝난다
        val token = when (provider) {
            SocialProvider.GOOGLE, SocialProvider.KAKAO, SocialProvider.NAVER -> accessToken!!
            SocialProvider.APPLE -> idToken!!
            SocialProvider.EMAIL -> throw AuthException.mobileLoginNotSupported()
        }
        return MobileLoginCommand(provider = provider, token = token)
    }
}

data class RefreshTokenRequest(
    val refreshToken: String
) {
    fun toCommand(): RefreshTokenCommand {
        return RefreshTokenCommand(refreshToken = refreshToken)
    }
}

data class LogoutRequest(
    @field:NotBlank(message = "deviceId는 필수입니다")
    val deviceId: String
)
