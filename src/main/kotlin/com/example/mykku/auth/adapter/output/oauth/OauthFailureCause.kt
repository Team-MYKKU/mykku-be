package com.example.mykku.auth.adapter.output.oauth

enum class OauthFailureCause(private val description: String) {
    AUDIENCE_NOT_ALLOWED("토큰 발급 대상이 허용 목록에 없습니다"),
    AUDIENCE_TOKEN_REJECTED("발급 대상 확인 호출이 토큰을 무효로 응답했습니다");

    val tag: String
        get() = "cause=$name"

    fun describe(detail: String? = null): String {
        val suffix = detail?.let { ", $it" }.orEmpty()
        return "$description($tag$suffix)"
    }
}
