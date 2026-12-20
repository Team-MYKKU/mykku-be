package com.example.mykku.auth.application.dto

import com.example.mykku.member.domain.vo.SocialProvider

data class MobileLoginCommand(
    val provider: SocialProvider,
    // 제공자가 검증할 토큰 하나다. GOOGLE·KAKAO·NAVER는 accessToken, APPLE은 idToken이다
    val token: String
)

data class RefreshTokenCommand(
    val refreshToken: String
)

data class LogoutCommand(
    val memberPk: Long,
    val deviceId: String
)
