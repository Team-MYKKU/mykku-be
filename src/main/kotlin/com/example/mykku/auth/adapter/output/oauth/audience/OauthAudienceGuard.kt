package com.example.mykku.auth.adapter.output.oauth.audience

import com.example.mykku.member.domain.vo.SocialProvider

interface OauthAudienceGuard {

    fun checkAccessToken(provider: SocialProvider, accessToken: String, userInfoStartedNanos: Long)

    fun checkAppleAudience(audience: Collection<String>?)

    companion object {
        val DISABLED: OauthAudienceGuard = object : OauthAudienceGuard {
            override fun checkAccessToken(provider: SocialProvider, accessToken: String, userInfoStartedNanos: Long) =
                Unit

            override fun checkAppleAudience(audience: Collection<String>?) = Unit
        }
    }
}
