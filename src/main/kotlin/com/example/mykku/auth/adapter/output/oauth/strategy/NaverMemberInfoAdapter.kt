package com.example.mykku.auth.adapter.output.oauth.strategy

import com.example.mykku.auth.adapter.output.oauth.OAuthMemberExtractor
import com.example.mykku.auth.adapter.output.oauth.client.NaverOauthClient
import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.auth.application.port.output.OAuthMemberInfoPort
import com.example.mykku.member.domain.vo.SocialProvider
import org.springframework.stereotype.Component

@Component
class NaverMemberInfoAdapter(
    private val naverOauthClient: NaverOauthClient,
    private val oauthMemberExtractor: OAuthMemberExtractor
) : OAuthMemberInfoPort {

    override fun supports(provider: SocialProvider): Boolean {
        return provider == SocialProvider.NAVER
    }

    override fun fetchMemberInfo(token: String): OAuthMemberInfo {
        val userInfo = naverOauthClient.verifyAndGetUserInfo(token)
        return oauthMemberExtractor.extractFromNaver(userInfo)
    }
}
