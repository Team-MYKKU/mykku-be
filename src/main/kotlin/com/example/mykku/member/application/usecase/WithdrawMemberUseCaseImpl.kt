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

    override fun execute(memberId: MemberPk) {
        val member = memberRepository.findById(memberId)
            ?: throw MemberException.memberNotFound()
        memberRepository.deleteById(memberId)
        profileImageObservation.memberWithdrawn(memberId.value, member.profileImage)
    }
}
