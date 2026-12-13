package com.example.mykku.admin.service

import com.example.mykku.admin.config.AdminOfficialAccountProperties
import com.example.mykku.admin.dto.feed.OfficialAccountStatus
import com.example.mykku.admin.exception.OfficialAccountException
import com.example.mykku.admin.exception.OfficialAccountProblem
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class AdminOfficialAccount(
    private val properties: AdminOfficialAccountProperties,
    private val memberRepository: MemberRepository
) {

    fun status(): OfficialAccountStatus {
        val configured = configuredMemberId()
        val member = configured?.let { memberRepository.findByMemberId(it) }
        return OfficialAccountStatus(configured, member?.memberId, member?.nickname, problemOf(configured, member))
    }

    fun requireMember(): Member {
        val configured = configuredMemberId()
        val member = configured?.let { memberRepository.findByMemberId(it) }
        problemOf(configured, member)?.let { throw OfficialAccountException(it) }
        return checkNotNull(member)
    }

    private fun configuredMemberId(): String? = properties.memberId.trim().ifEmpty { null }

    private fun problemOf(configured: String?, member: Member?): OfficialAccountProblem? = when {
        configured == null -> OfficialAccountProblem.NOT_CONFIGURED
        member == null -> OfficialAccountProblem.MEMBER_NOT_FOUND
        !member.isProfileComplete -> OfficialAccountProblem.PROFILE_INCOMPLETE
        else -> null
    }
}
