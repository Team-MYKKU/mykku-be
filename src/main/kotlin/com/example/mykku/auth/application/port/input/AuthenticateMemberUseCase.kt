package com.example.mykku.auth.application.port.input

import com.example.mykku.member.domain.entity.Member

interface AuthenticateMemberUseCase {
    /**
     * 액세스 토큰의 회원을 돌려준다. 토큰을 쓸 수 없거나 회원이 없으면 null이다.
     * 토큰을 검증하기 전에는 DB에 접근하지 않는다.
     */
    fun authenticate(accessToken: String): Member?
}
