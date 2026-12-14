package com.example.mykku.auth.application.usecase

import com.example.mykku.auth.application.dto.LoginResult
import com.example.mykku.auth.application.dto.MobileLoginCommand
import com.example.mykku.auth.application.port.input.MobileLoginUseCase
import com.example.mykku.auth.application.port.output.OAuthMemberInfoPort
import com.example.mykku.auth.exception.AuthException
import org.springframework.stereotype.Service

@Service
class MobileLoginUseCaseImpl(
    private val oauthMemberInfoPorts: List<OAuthMemberInfoPort>,
    private val socialMemberLoginService: SocialMemberLoginService
) : MobileLoginUseCase {

    override fun login(command: MobileLoginCommand): LoginResult {
        val oauthMemberInfoPort = oauthMemberInfoPorts.firstOrNull { it.supports(command.provider) }
            ?: throw AuthException.oauthUserInfoFailed()

        val memberInfo = oauthMemberInfoPort.fetchMemberInfo(command.token)
        return socialMemberLoginService.loginOrSignUp(memberInfo)
    }
}
