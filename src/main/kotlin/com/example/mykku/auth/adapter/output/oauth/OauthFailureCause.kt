package com.example.mykku.auth.adapter.output.oauth

import io.jsonwebtoken.JwtException
import org.springframework.web.client.ResourceAccessException

enum class OauthFailureCause(private val description: String) {
    AUDIENCE_NOT_ALLOWED("토큰 발급 대상이 허용 목록에 없습니다"),
    AUDIENCE_TOKEN_REJECTED("발급 대상 확인 호출이 토큰을 무효로 응답했습니다"),
    UPSTREAM_IO("OAuth 제공자 호출이 입출력 오류로 실패했습니다"),
    TOKEN_INVALID("토큰 검증에 실패했습니다"),
    TOKEN_NO_EXP("Apple idToken에 exp 클레임이 없습니다"),
    UNEXPECTED("OAuth 처리 중 예상하지 못한 오류가 났습니다"),
    JWKS_FETCH_FAILED("Apple 공개키를 가져오지 못했습니다"),
    JWKS_PARSE_FAILED("Apple 공개키 응답을 해석하지 못했습니다"),
    KID_NOT_FOUND("Apple 공개키 목록에 idToken의 kid가 없습니다"),
    KID_REFETCH_THROTTLED("캐시에 없는 idToken kid이고 마지막 Apple 공개키 조회 뒤 재조회 간격이 지나지 않았습니다"),
    KID_RETIRED("Apple 공개키 목록에서 빠진 지 기준 시간이 지난 키로 서명된 idToken입니다");

    val tag: String
        get() = "cause=$name"

    fun describe(detail: String? = null): String {
        val suffix = detail?.let { ", $it" }.orEmpty()
        return "$description($tag$suffix)"
    }

    companion object {
        fun ofUserInfoFailure(exception: Exception): OauthFailureCause = when (exception) {
            is ResourceAccessException -> UPSTREAM_IO
            is JwtException -> TOKEN_INVALID
            else -> UNEXPECTED
        }
    }
}
