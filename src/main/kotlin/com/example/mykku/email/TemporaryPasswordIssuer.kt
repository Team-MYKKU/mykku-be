package com.example.mykku.email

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
    private val temporaryPasswordLimiter: TemporaryPasswordLimiter
) {

    @Transactional
    fun issue(issuance: TemporaryPasswordIssuance) {
        val member = memberRepository.findByEmail(issuance.email)
            ?: throw EmailAuthException.invalidEmailOrPassword()
        val reservation = temporaryPasswordLimiter.reserve(member.id.value, issuance.email, issuance.budget)
        issuance.reservation = reservation
        if (reservation.skipsIssue) {
            return
        }
        replacePassword(member, issuance.email)
        issuance.issuedMemberPk = member.id.value
    }

    private fun replacePassword(member: Member, email: String) {
        val temporaryPassword = TemporaryPasswordGenerator.generate()
        val encodedPassword = passwordEncoder.encode(temporaryPassword)!!

        member.changePassword(encodedPassword)
        memberRepository.save(member)

        try {
            emailSender.sendTemporaryPassword(
                to = email,
                temporaryPassword = temporaryPassword
            )
        } catch (e: Exception) {
            throw EmailAuthException.emailSendFailed(e)
        }
    }
}
