package com.example.mykku.member.application.usecase

import com.example.mykku.member.application.port.input.WithdrawMemberUseCase
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.application.port.output.ProfileImageObservationPort
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.exception.MemberException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class WithdrawMemberUseCaseImpl(
    private val memberRepository: MemberRepository,
    private val profileImageObservation: ProfileImageObservationPort
) : WithdrawMemberUseCase {

    override fun execute(memberPk: MemberPk) {
        val member = memberRepository.findById(memberPk)
            ?: throw MemberException.memberNotFound()
        memberRepository.deleteById(memberPk)
        profileImageObservation.memberWithdrawn(memberPk.value, member.profileImage)
    }
}
