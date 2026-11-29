package com.example.mykku.auth.application.usecase

import com.example.mykku.auth.application.dto.LoginResult
import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.auth.application.port.output.MemberAuthPort
import com.example.mykku.auth.application.port.output.TokenProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class SocialMemberLoginService(
    private val memberAuthPort: MemberAuthPort,
    private val tokenProvider: TokenProvider
) {

    @Transactional
    fun loginOrSignUp(memberInfo: OAuthMemberInfo): LoginResult {
        val (member, isExistingUser) = memberAuthPort.findOrCreate(memberInfo)
        return tokenProvider.createLoginResult(member, memberInfo.email, isExistingUser)
    }
}
