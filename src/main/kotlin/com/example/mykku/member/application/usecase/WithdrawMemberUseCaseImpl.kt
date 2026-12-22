package com.example.mykku.member.application.usecase

import com.example.mykku.auth.exception.AuthException
import com.example.mykku.member.application.port.input.WithdrawMemberUseCase
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.application.port.output.ProfileImageObservationPort
import com.example.mykku.member.domain.vo.MemberPk
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class WithdrawMemberUseCaseImpl(
    private val memberRepository: MemberRepository,
    private val profileImageObservation: ProfileImageObservationPort
) : WithdrawMemberUseCase {

    override fun execute(memberPk: MemberPk) {
        val profileImage = memberRepository.findById(memberPk)?.profileImage
        if (!memberRepository.deleteById(memberPk)) throw AuthException.unauthorized()
        profileImageObservation.memberWithdrawn(memberPk.value, profileImage)
    }
}
