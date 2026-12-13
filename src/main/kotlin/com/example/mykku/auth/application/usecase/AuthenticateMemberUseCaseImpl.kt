package com.example.mykku.auth.application.usecase

import com.example.mykku.auth.application.port.input.AuthenticateMemberUseCase
import com.example.mykku.auth.application.port.output.MemberAuthPort
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.member.domain.entity.Member
import org.springframework.stereotype.Service

// 트랜잭션을 열지 않는다. 열면 DB 장애 때 무효 토큰 요청도 커넥션을 얻다가 실패해 401이 아니라 500이 된다
@Service
class AuthenticateMemberUseCaseImpl(
    private val tokenProvider: TokenProvider,
    private val memberAuthPort: MemberAuthPort
) : AuthenticateMemberUseCase {

    override fun authenticate(accessToken: String): Member? {
        if (!tokenProvider.validateToken(accessToken) || !tokenProvider.isAccessToken(accessToken)) {
            return null
        }
        val memberId = tokenProvider.getMemberIdFromToken(accessToken)
        return memberAuthPort.findById(memberId)
    }
}
