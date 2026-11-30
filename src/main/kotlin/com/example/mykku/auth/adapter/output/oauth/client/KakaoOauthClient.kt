package com.example.mykku.auth.adapter.output.oauth.client

import com.example.mykku.auth.adapter.output.oauth.audience.OauthAudienceGuard
import com.example.mykku.auth.adapter.output.oauth.dto.KakaoUserInfo
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.member.domain.vo.SocialProvider
import org.springframework.http.HttpHeaders
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient

@Component
class KakaoOauthClient(
    private val restClient: RestClient,
    private val audienceGuard: OauthAudienceGuard = OauthAudienceGuard.DISABLED
) : AbstractOauthClient() {

    fun verifyAndGetUserInfo(accessToken: String): KakaoUserInfo {
        val userInfoStartedNanos = System.nanoTime()
        val userInfo = executeOauthRequest("KAKAO") {
            restClient.get()
                .uri("https://kapi.kakao.com/v2/user/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $accessToken")
                .retrieve()
                .body(KakaoUserInfo::class.java)
                ?: throw AuthException.oauthUserInfoFailed()
        }
        audienceGuard.checkAccessToken(SocialProvider.KAKAO, accessToken, userInfoStartedNanos)
        return userInfo
    }
}
