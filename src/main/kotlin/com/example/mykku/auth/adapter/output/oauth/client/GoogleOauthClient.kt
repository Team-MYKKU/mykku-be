package com.example.mykku.auth.adapter.output.oauth.client

import com.example.mykku.auth.adapter.output.oauth.audience.OauthAudienceGuard
import com.example.mykku.auth.adapter.output.oauth.dto.GoogleUserInfo
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.member.domain.vo.SocialProvider
import org.springframework.http.HttpHeaders
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient

@Component
class GoogleOauthClient(
    private val restClient: RestClient,
    private val audienceGuard: OauthAudienceGuard = OauthAudienceGuard.DISABLED
) : AbstractOauthClient() {

    fun verifyAndGetUserInfo(accessToken: String): GoogleUserInfo {
        val userInfoStartedNanos = System.nanoTime()
        val userInfo = executeOauthRequest("GOOGLE") {
            restClient.get()
                .uri("https://www.googleapis.com/oauth2/v2/userinfo")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $accessToken")
                .retrieve()
                .body(GoogleUserInfo::class.java)
                ?: throw AuthException.oauthUserInfoFailed()
        }
        audienceGuard.checkAccessToken(SocialProvider.GOOGLE, accessToken, userInfoStartedNanos)
        return userInfo
    }
}
