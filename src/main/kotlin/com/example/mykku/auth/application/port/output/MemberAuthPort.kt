package com.example.mykku.auth.application.port.output

import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.member.domain.entity.Member

interface MemberAuthPort {
    fun findBySocialAccount(memberInfo: OAuthMemberInfo): Member?
    fun signUp(memberInfo: OAuthMemberInfo): Member
    fun findById(memberPk: Long): Member?
}
