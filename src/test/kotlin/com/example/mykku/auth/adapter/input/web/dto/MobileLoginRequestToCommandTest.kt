package com.example.mykku.auth.adapter.input.web.dto

import com.example.mykku.auth.application.dto.MobileLoginCommand
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

@DisplayName("MobileLoginRequest.toCommand - 제공자가 검증할 토큰 하나만 명령에 담는다")
class MobileLoginRequestToCommandTest {

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER"])
    fun `GOOGLE·KAKAO·NAVER는 idToken이 함께 와도 accessToken을 담는다`(provider: SocialProvider) {
        val command = MobileLoginRequest(provider, accessToken = "access", idToken = "id").toCommand()

        assertThat(command).isEqualTo(MobileLoginCommand(provider, "access"))
    }

    @Test
    fun `APPLE은 accessToken이 함께 와도 idToken을 담는다`() {
        val command = MobileLoginRequest(SocialProvider.APPLE, accessToken = "access", idToken = "id").toCommand()

        assertThat(command).isEqualTo(MobileLoginCommand(SocialProvider.APPLE, "id"))
    }
}
