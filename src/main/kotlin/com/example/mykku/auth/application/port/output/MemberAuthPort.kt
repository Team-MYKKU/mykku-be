package com.example.mykku.auth.application.port.output

import com.example.mykku.auth.application.dto.FindOrCreateResult
import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.member.domain.entity.Member

interface MemberAuthPort {
    fun findOrCreate(memberInfo: OAuthMemberInfo): FindOrCreateResult
    fun findBySocialAccount(memberInfo: OAuthMemberInfo): Member?
    fun findById(memberPk: Long): Member?
}
