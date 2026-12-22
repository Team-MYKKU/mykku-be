package com.example.mykku.member.application.usecase

import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import org.springframework.dao.OptimisticLockingFailureException

private const val MEMBER_GONE = "회원 정보를 바꾸는 동안 회원 행이 없어져 저장하지 못했습니다"

internal fun MemberRepository.saveOnLatest(requested: Member, change: (Member) -> Unit): Member {
    change(requested)
    val latest = findById(requested.id) ?: throw memberGone(requested.id)
    change(latest)
    return save(latest)
}

internal fun memberGone(memberPk: MemberPk): OptimisticLockingFailureException =
    OptimisticLockingFailureException("$MEMBER_GONE: memberPk=${memberPk.value}")
