package com.example.mykku.admin.service

import com.example.mykku.admin.config.AdminOfficialAccountProperties
import com.example.mykku.admin.dto.feed.OfficialAccountStatus
import com.example.mykku.admin.exception.OfficialAccountException
import com.example.mykku.admin.exception.OfficialAccountProblem
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class AdminOfficialAccount(
    private val properties: AdminOfficialAccountProperties,
    private val memberRepository: MemberRepository
) {

    fun status(): OfficialAccountStatus {
        val lookup = lookup()
        return OfficialAccountStatus(
            configuredMemberPk = lookup.memberPk,
            configuredMemberId = lookup.memberId,
            memberId = lookup.member?.memberId,
            nickname = lookup.member?.nickname,
            problem = lookup.problem()
        )
    }

    fun requireMember(): Member {
        val lookup = lookup()
        lookup.problem()?.let { throw OfficialAccountException(it) }
        return checkNotNull(lookup.member)
    }

    private fun lookup(): Lookup {
        val memberPk = properties.memberPk
        val memberId = properties.memberId.trim().ifEmpty { null }
        if (memberPk == null || memberId == null) return Lookup(memberPk, memberId, null)
        return Lookup(memberPk, memberId, memberRepository.findById(MemberPk.of(memberPk)))
    }

    private class Lookup(val memberPk: Long?, val memberId: String?, val member: Member?) {
        fun problem(): OfficialAccountProblem? = when {
            memberPk == null || memberId == null -> OfficialAccountProblem.NOT_CONFIGURED
            member == null -> OfficialAccountProblem.MEMBER_NOT_FOUND
            member.memberId != memberId -> OfficialAccountProblem.MEMBER_ID_MISMATCH
            !member.isProfileComplete -> OfficialAccountProblem.PROFILE_INCOMPLETE
            else -> null
        }
    }
}
