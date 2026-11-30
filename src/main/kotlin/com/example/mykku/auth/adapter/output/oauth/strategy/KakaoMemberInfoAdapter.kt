package com.example.mykku.auth.adapter.output.oauth.strategy

import com.example.mykku.auth.adapter.output.oauth.OAuthMemberExtractor
import com.example.mykku.auth.adapter.output.oauth.client.KakaoOauthClient
import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.auth.application.port.output.OAuthMemberInfoPort
import com.example.mykku.member.domain.vo.SocialProvider
import org.springframework.stereotype.Component

@Component
class KakaoMemberInfoAdapter(
    private val kakaoOauthClient: KakaoOauthClient,
    private val oauthMemberExtractor: OAuthMemberExtractor
) : OAuthMemberInfoPort {

    override fun supports(provider: SocialProvider): Boolean {
        return provider == SocialProvider.KAKAO
    }

    override fun fetchMemberInfo(token: String): OAuthMemberInfo {
        val userInfo = kakaoOauthClient.verifyAndGetUserInfo(token)
        return oauthMemberExtractor.extractFromKakao(userInfo)
    }
}
