package com.example.mykku.auth.adapter.output.oauth.strategy

import com.example.mykku.auth.adapter.output.oauth.OAuthMemberExtractor
import com.example.mykku.auth.adapter.output.oauth.client.GoogleOauthClient
import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.auth.application.port.output.OAuthMemberInfoPort
import com.example.mykku.member.domain.vo.SocialProvider
import org.springframework.stereotype.Component

@Component
class GoogleMemberInfoAdapter(
    private val googleOauthClient: GoogleOauthClient,
    private val oauthMemberExtractor: OAuthMemberExtractor
) : OAuthMemberInfoPort {

    override fun supports(provider: SocialProvider): Boolean {
        return provider == SocialProvider.GOOGLE
    }

    override fun fetchMemberInfo(token: String): OAuthMemberInfo {
        val userInfo = googleOauthClient.verifyAndGetUserInfo(token)
        return oauthMemberExtractor.extractFromGoogle(userInfo)
    }
}
