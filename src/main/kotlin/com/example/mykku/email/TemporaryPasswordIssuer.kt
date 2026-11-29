package com.example.mykku.email

import com.example.mykku.auth.application.dto.CredentialChange
import com.example.mykku.auth.application.port.output.SessionObservationPort
import com.example.mykku.email.exception.EmailAuthException
import com.example.mykku.email.limit.TemporaryPasswordLimiter
import com.example.mykku.email.tool.EmailSender
import com.example.mykku.email.util.TemporaryPasswordGenerator
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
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
        val member = memberRepository.findByEmail(issuance.email)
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
        memberRepository.save(delivered.member)
        sessionObservationPort.credentialChanged(delivered.member.id.value, CredentialChange.TEMPORARY_PASSWORD)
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

        member.changePassword(encodedPassword)
        return DeliveredTemporaryPassword(member)
    }
}
