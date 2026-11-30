package com.example.mykku.auth.adapter.output.oauth.strategy

import com.example.mykku.auth.adapter.output.oauth.OAuthMemberExtractor
import com.example.mykku.auth.adapter.output.oauth.client.AppleOauthClient
import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.auth.application.port.output.OAuthMemberInfoPort
import com.example.mykku.member.domain.vo.SocialProvider
import org.springframework.stereotype.Component

@Component
class AppleMemberInfoAdapter(
    private val appleOauthClient: AppleOauthClient,
    private val oauthMemberExtractor: OAuthMemberExtractor
) : OAuthMemberInfoPort {

    override fun supports(provider: SocialProvider): Boolean {
        return provider == SocialProvider.APPLE
    }

    override fun fetchMemberInfo(token: String): OAuthMemberInfo {
        val userInfo = appleOauthClient.verifyAndGetUserInfo(token)
        return oauthMemberExtractor.extractFromApple(userInfo)
    }
}
