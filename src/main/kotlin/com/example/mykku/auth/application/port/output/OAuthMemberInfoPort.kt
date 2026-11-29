package com.example.mykku.auth.application.port.output

import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.member.domain.vo.SocialProvider

interface OAuthMemberInfoPort {
    fun supports(provider: SocialProvider): Boolean
    fun fetchMemberInfo(token: String): OAuthMemberInfo
}
