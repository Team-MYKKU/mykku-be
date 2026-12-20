package com.example.mykku.auth

import org.springframework.restdocs.payload.FieldDescriptor
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath

enum class LoginTokenRowOrder {
    TOKEN_TYPE_ROW_BEFORE_REFRESH_TOKEN,
    REFRESH_TOKEN_ROW_BEFORE_TOKEN_TYPE
}

data class LoginResponseDescriptions(
    val profileNullCondition: String,
    val emailDescription: String,
    val profileImageRule: String?,
    val isExistingUserDescription: String,
    val isProfileCompleteRule: String?,
    val dataDescription: String = "로그인 응답 데이터"
)

object LoginResponseDocumentFields {

    const val TOKEN_TYPE_DESCRIPTION =
        "토큰 타입. 항상 \"Bearer\" (인증 헤더는 Authorization: Bearer {JWT 액세스 토큰} 형식)"
    const val ACCESS_TOKEN_EXPIRES_IN_DESCRIPTION =
        "액세스 토큰 유효 기간(밀리초). 발급 시점부터의 상대 시간이며 만료 시각 타임스탬프가 아님 " +
            "(예: 86400000 = 24시간)"
    const val REFRESH_TOKEN_EXPIRES_IN_DESCRIPTION =
        "리프레시 토큰 유효 기간(밀리초). 발급 시점부터의 상대 시간이며 만료 시각 타임스탬프가 아님 " +
            "(예: 1209600000 = 14일)"
    const val NULL_UNTIL_SET =
        "아직 설정하지 않았으면 null. 아이디·닉네임 중 하나만 설정한 회원도 있어 isProfileComplete=false여도 값이 있을 수 있음"
    private const val ACCESS_TOKEN_DESCRIPTION = "JWT 액세스 토큰. 인증이 필요한 API의 Authorization 헤더에 사용"
    private const val REFRESH_TOKEN_DESCRIPTION = "JWT 리프레시 토큰. 액세스 토큰 갱신(POST /api/v1/auth/refresh)에 사용"
    private const val MEMBER_ID_DESCRIPTION = "사용자 아이디 (화면에 노출되는 문자열 ID, 영문·숫자 최대 16자, DB PK 아님)"
    private const val NICKNAME_DESCRIPTION = "닉네임 (최대 10자)"
    private const val PROFILE_IMAGE_DESCRIPTION =
        "회원 프로필 이미지 URL. 이미지가 없으면 빈 문자열(\"\")이며 null은 반환되지 않음"
    private const val IS_PROFILE_COMPLETE_DESCRIPTION =
        "프로필 설정 완료 여부 (true: memberId와 nickname이 모두 설정됨, " +
            "false: 하나라도 미설정. 둘 다 없으면 프로필 설정 API(POST /api/v1/members/setup-profile), " +
            "memberId가 이미 있으면 프로필 수정 API(PATCH /api/v1/members/me)로 nickname 설정. " +
            "프로필 설정 API는 이미 있는 본인 memberId도 중복(MB302)으로 거절함)"

    fun fields(descriptions: LoginResponseDescriptions, rowOrder: LoginTokenRowOrder): Array<FieldDescriptor> =
        (headFields(descriptions) + tokenFields(rowOrder) + expiryFields() + memberFields(descriptions) +
            userStateFields(descriptions)).toTypedArray()

    private fun headFields(descriptions: LoginResponseDescriptions): List<FieldDescriptor> = listOf(
        fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
        fieldWithPath("data").type(JsonFieldType.OBJECT).description(descriptions.dataDescription)
    )

    private fun tokenFields(rowOrder: LoginTokenRowOrder): List<FieldDescriptor> {
        val accessToken = fieldWithPath("data.accessToken").type(JsonFieldType.STRING)
            .description(ACCESS_TOKEN_DESCRIPTION)
        val tokenType = fieldWithPath("data.tokenType").type(JsonFieldType.STRING)
            .description(TOKEN_TYPE_DESCRIPTION)
        val refreshToken = fieldWithPath("data.refreshToken").type(JsonFieldType.STRING)
            .description(REFRESH_TOKEN_DESCRIPTION)
        return when (rowOrder) {
            LoginTokenRowOrder.TOKEN_TYPE_ROW_BEFORE_REFRESH_TOKEN -> listOf(accessToken, tokenType, refreshToken)
            LoginTokenRowOrder.REFRESH_TOKEN_ROW_BEFORE_TOKEN_TYPE -> listOf(accessToken, refreshToken, tokenType)
        }
    }

    private fun expiryFields(): List<FieldDescriptor> = listOf(
        fieldWithPath("data.accessTokenExpiresIn").type(JsonFieldType.NUMBER)
            .description(ACCESS_TOKEN_EXPIRES_IN_DESCRIPTION),
        fieldWithPath("data.refreshTokenExpiresIn").type(JsonFieldType.NUMBER)
            .description(REFRESH_TOKEN_EXPIRES_IN_DESCRIPTION)
    )

    private fun memberFields(descriptions: LoginResponseDescriptions): List<FieldDescriptor> = listOf(
        fieldWithPath("data.member").type(JsonFieldType.OBJECT).description("회원 정보"),
        fieldWithPath("data.member.memberId").type(JsonFieldType.STRING)
            .description("$MEMBER_ID_DESCRIPTION. ${descriptions.profileNullCondition}")
            .optional(),
        fieldWithPath("data.member.email").type(JsonFieldType.STRING).description(descriptions.emailDescription),
        fieldWithPath("data.member.nickname").type(JsonFieldType.STRING)
            .description("$NICKNAME_DESCRIPTION. ${descriptions.profileNullCondition}")
            .optional(),
        fieldWithPath("data.member.profileImage").type(JsonFieldType.STRING)
            .description(withRule(PROFILE_IMAGE_DESCRIPTION, descriptions.profileImageRule))
    )

    private fun userStateFields(descriptions: LoginResponseDescriptions): List<FieldDescriptor> = listOf(
        fieldWithPath("data.isExistingUser").type(JsonFieldType.BOOLEAN)
            .description(descriptions.isExistingUserDescription),
        fieldWithPath("data.isProfileComplete").type(JsonFieldType.BOOLEAN)
            .description(withRule(IS_PROFILE_COMPLETE_DESCRIPTION, descriptions.isProfileCompleteRule))
    )

    private fun withRule(base: String, rule: String?): String = rule?.let { "$base. $it" } ?: base
}
