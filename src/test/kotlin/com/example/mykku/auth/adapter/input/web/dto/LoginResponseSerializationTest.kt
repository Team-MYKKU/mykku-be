package com.example.mykku.auth.adapter.input.web.dto

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.application.dto.LoginResult
import com.example.mykku.auth.application.dto.MemberInfoResult
import com.example.mykku.common.dto.ApiResponse
import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("로그인 응답 직렬화 바이트 고정 (앱 ObjectMapper)")
class LoginResponseSerializationTest : BaseControllerTest() {

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Test
    fun `프로필을 마친 기존 회원의 로그인 응답은 필드 순서와 값이 develop에서 관측한 바이트 그대로다`() {
        val result = loginResult(MemberInfoResult("mykkuuser01", "user@gmail.com", "홍길동", PROFILE_IMAGE), true)

        assertThat(String(serialize(result), UTF_8)).isEqualTo(COMPLETE_MEMBER_JSON)
    }

    @Test
    fun `신규 회원의 null memberId·nickname·profileImage는 생략하지 않고 null로 쓴다`() {
        val result = loginResult(MemberInfoResult(null, "kakao_3001@kakao.com", null, null), false)

        assertThat(String(serialize(result), UTF_8)).isEqualTo(NEW_MEMBER_JSON)
    }

    @Test
    fun `LoginResponse from은 LoginResult의 모든 값과 tokenType을 그대로 옮긴다`() {
        val result = loginResult(MemberInfoResult("id", "e@example.com", "닉", ""), true).copy(tokenType = "Custom")

        val response = LoginResponse.from(result)

        assertThat(response).isEqualTo(
            LoginResponse(
                "access-token-value", "refresh-token-value", "Custom", ACCESS_EXPIRES_IN, REFRESH_EXPIRES_IN,
                MemberInfo("id", "e@example.com", "닉", ""), isExistingUser = true, isProfileComplete = true
            )
        )
    }

    private fun serialize(result: LoginResult): ByteArray =
        objectMapper.writeValueAsBytes(ApiResponse("로그인 성공", LoginResponse.from(result)))

    private fun loginResult(member: MemberInfoResult, complete: Boolean): LoginResult = LoginResult(
        accessToken = "access-token-value",
        refreshToken = "refresh-token-value",
        accessTokenExpiresIn = ACCESS_EXPIRES_IN,
        refreshTokenExpiresIn = REFRESH_EXPIRES_IN,
        member = member,
        isExistingUser = complete,
        isProfileComplete = complete
    )

    private companion object {
        const val ACCESS_EXPIRES_IN = 86400000L
        const val REFRESH_EXPIRES_IN = 1209600000L
        const val PROFILE_IMAGE = "https://lh3.googleusercontent.com/profile.jpg"
        const val COMPLETE_MEMBER_JSON = """{"message":"로그인 성공","data":{"accessToken":"access-token-value",""" +
            """"refreshToken":"refresh-token-value","tokenType":"Bearer","accessTokenExpiresIn":86400000,""" +
            """"refreshTokenExpiresIn":1209600000,"member":{"memberId":"mykkuuser01","email":"user@gmail.com",""" +
            """"nickname":"홍길동","profileImage":"https://lh3.googleusercontent.com/profile.jpg"},""" +
            """"isExistingUser":true,"isProfileComplete":true}}"""
        const val NEW_MEMBER_JSON = """{"message":"로그인 성공","data":{"accessToken":"access-token-value",""" +
            """"refreshToken":"refresh-token-value","tokenType":"Bearer","accessTokenExpiresIn":86400000,""" +
            """"refreshTokenExpiresIn":1209600000,"member":{"memberId":null,"email":"kakao_3001@kakao.com",""" +
            """"nickname":null,"profileImage":null},"isExistingUser":false,"isProfileComplete":false}}"""
    }
}
