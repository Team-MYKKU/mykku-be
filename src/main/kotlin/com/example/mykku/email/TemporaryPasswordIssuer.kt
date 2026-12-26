package com.example.mykku.email

import com.example.mykku.auth.application.dto.CredentialChange
import com.example.mykku.auth.application.port.output.SessionObservationPort
import com.example.mykku.email.exception.EmailAuthException
import com.example.mykku.email.limit.TemporaryPasswordLimiter
import com.example.mykku.email.tool.EmailSender
import com.example.mykku.email.util.TemporaryPasswordGenerator
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

@Component
class TemporaryPasswordIssuer(
    private val emailSender: EmailSender,
    private val memberRepository: MemberRepository,
    private val passwordEncoder: PasswordEncoder,
    private val temporaryPasswordLimiter: TemporaryPasswordLimiter,
    private val sessionObservationPort: SessionObservationPort
) {

    fun deliver(issuance: TemporaryPasswordIssuance): DeliveredTemporaryPassword? {
        val member = SameEmailMembers(issuance.email, memberRepository.findAllByEmailOrderByIdAsc(issuance.email))
            .temporaryPasswordTarget()
            ?: throw EmailAuthException.invalidEmailOrPassword()
        val reservation = temporaryPasswordLimiter.reserve(member.id.value, issuance.email, issuance.budget)
        issuance.reservation = reservation
        if (reservation.skipsIssue) {
            return null
        }
        return deliverTemporaryPassword(member, issuance.email)
    }

    @Transactional
    fun store(delivered: DeliveredTemporaryPassword) {
        if (!memberRepository.updatePassword(MemberPk(delivered.memberPk), delivered.encodedPassword)) {
            throw OptimisticLockingFailureException("$MEMBER_GONE: memberPk=${delivered.memberPk}")
        }
        sessionObservationPort.credentialChanged(delivered.memberPk, CredentialChange.TEMPORARY_PASSWORD)
    }

    private fun deliverTemporaryPassword(member: Member, email: String): DeliveredTemporaryPassword {
        val temporaryPassword = TemporaryPasswordGenerator.generate()
        val encodedPassword = passwordEncoder.encode(temporaryPassword)!!

        try {
            emailSender.sendTemporaryPassword(
                to = email,
                temporaryPassword = temporaryPassword
            )
        } catch (e: Exception) {
            throw EmailAuthException.emailSendFailed(e)
        }

        return DeliveredTemporaryPassword(member.id.value, encodedPassword)
    }

    private companion object {
        const val MEMBER_GONE = "임시 비밀번호를 보내는 동안 회원 행이 없어져 저장하지 못했습니다"
    }
}
