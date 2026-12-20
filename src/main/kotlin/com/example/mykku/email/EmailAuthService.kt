package com.example.mykku.email

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.auth.application.dto.CredentialChange
import com.example.mykku.auth.application.dto.LoginResult
import com.example.mykku.auth.application.port.output.SessionObservationPort
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.common.domain.PasswordPolicy
import com.example.mykku.common.exception.CommonException
import com.example.mykku.common.redis.RedisCallBudget
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.exception.EmailAuthException
import com.example.mykku.email.limit.EmailAuthLimitProperties
import com.example.mykku.email.limit.SendReservation
import com.example.mykku.email.limit.TemporaryPasswordLimiter
import com.example.mykku.email.limit.VerificationAttemptLimiter
import com.example.mykku.email.limit.VerificationSendLimiter
import com.example.mykku.email.limit.VerificationSubject
import com.example.mykku.email.signup.SignupVerificationMarker
import com.example.mykku.email.tool.EmailSender
import com.example.mykku.email.tool.RedisVerificationCodeManager
import com.example.mykku.email.util.EmailMasking
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.application.port.output.MemberRepository
import org.slf4j.LoggerFactory
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

@Service
class EmailAuthService(
    private val emailSender: EmailSender,
    private val redisVerificationCodeManager: RedisVerificationCodeManager,
    private val memberRepository: MemberRepository,
    private val passwordEncoder: PasswordEncoder,
    private val tokenProvider: TokenProvider,
    private val activityEventPublisher: ActivityEventPublisher,
    private val sendLimiter: VerificationSendLimiter,
    private val attemptLimiter: VerificationAttemptLimiter,
    private val limitProperties: EmailAuthLimitProperties,
    private val temporaryPasswordIssuer: TemporaryPasswordIssuer,
    private val temporaryPasswordLimiter: TemporaryPasswordLimiter,
    private val signupVerificationMarker: SignupVerificationMarker,
    private val sessionObservationPort: SessionObservationPort,
    private val transactionTemplate: TransactionTemplate
) {

    private val log = LoggerFactory.getLogger(EmailAuthService::class.java)

    fun sendVerificationCode(email: String, purpose: VerificationPurpose) {
        if (purpose == VerificationPurpose.SIGNUP && memberRepository.existsByEmail(email)) {
            throw EmailAuthException.emailAlreadyExists()
        }
        val subject = VerificationSubject(email, purpose)
        val budget = newBudget()
        val reservation = sendLimiter.reserve(subject, budget)
        if (reservation.skipsSend) {
            return
        }
        if (!reservation.attemptsReset) {
            attemptLimiter.reset(subject, budget)
        }
        sendNewCode(email, purpose, reservation, budget)
    }

    private fun sendNewCode(
        email: String,
        purpose: VerificationPurpose,
        reservation: SendReservation,
        budget: RedisCallBudget
    ) {
        try {
            deliverNewCode(email, purpose)
        } catch (exception: Exception) {
            sendLimiter.release(reservation, budget)
            throw exception
        }
    }

    private fun deliverNewCode(email: String, purpose: VerificationPurpose) {
        val code = redisVerificationCodeManager.saveVerificationCode(email, purpose.name)

        try {
            emailSender.sendVerificationCode(
                to = email,
                code = code,
                purpose = purpose
            )
        } catch (e: Exception) {
            throw EmailAuthException.emailSendFailed(e)
        }
    }

    fun verifyCode(email: String, code: String, purpose: VerificationPurpose) {
        val budget = newBudget()
        consumeCode(email, code, purpose, budget)
        if (purpose == VerificationPurpose.SIGNUP) {
            signupVerificationMarker.mark(email, budget)
        }
    }

    private fun consumeCode(email: String, code: String, purpose: VerificationPurpose, budget: RedisCallBudget) {
        val savedCode = redisVerificationCodeManager.getVerificationCode(email, purpose.name)
            ?: throw EmailAuthException.verificationCodeExpired()
        val attempt = attemptLimiter.begin(VerificationSubject(email, purpose), savedCode, budget)
        if (attempt.rejected) {
            throw EmailAuthException.verificationCodeExpired()
        }
        if (savedCode != code) {
            attemptLimiter.fail(attempt, budget)
            throw EmailAuthException.invalidVerificationCode()
        }

        redisVerificationCodeManager.deleteVerificationCode(email, purpose.name)
        attemptLimiter.succeed(attempt, budget)
    }

    @Transactional
    fun signup(email: String, password: String): LoginResult {
        if (memberRepository.existsByEmail(email)) {
            throw EmailAuthException.emailAlreadyExists()
        }

        val savedMember = createEmailMember(email, password)
        activityEventPublisher.publish(ActivityEvent(savedMember.id.value, ActivityType.FIRST_LOGIN))
        signupVerificationMarker.signedUp(email)

        val result = tokenProvider.createLoginResult(savedMember, email, false)
        observeSessionStart(savedMember, result)
        return result
    }

    private fun createEmailMember(email: String, password: String): Member {
        PasswordPolicy.requireWithinMaxBytes(password)
        val member = Member.createEmailMember(
            email = email,
            password = passwordEncoder.encode(password)!!
        )

        return memberRepository.save(member)
    }

    @Transactional(readOnly = true)
    fun login(email: String, password: String): LoginResult {
        val member = memberRepository.findByEmail(email)
            ?: throw EmailAuthException.invalidEmailOrPassword()

        if (member.hasPlaceholderEmail || !passwordMatches(member, password)) {
            throw EmailAuthException.invalidEmailOrPassword()
        }

        val result = tokenProvider.createLoginResult(member, email, true)
        observeSessionStart(member, result)
        return result
    }

    private fun observeSessionStart(member: Member, result: LoginResult) {
        sessionObservationPort.sessionStarted(member.id.value, result.accessToken, result.refreshToken)
    }

    private fun passwordMatches(member: Member, password: String): Boolean =
        member.password != null && passwordEncoder.matches(password, member.password)

    fun resetPassword(email: String, code: String, newPassword: String) {
        val budget = newBudget()
        val savedCode = redisVerificationCodeManager.getVerificationCode(email, PASSWORD_RESET.name)
        val attempt = savedCode?.let { attemptLimiter.begin(VerificationSubject(email, PASSWORD_RESET), it, budget) }
        val reset = PasswordReset(email, code, newPassword, savedCode, attempt)
        try {
            transactionTemplate.executeWithoutResult { resetStoredPassword(reset) }
        } finally {
            settleResetAttempt(reset, budget)
        }
    }

    private fun resetStoredPassword(reset: PasswordReset) {
        val savedCode = reset.savedCode ?: throw EmailAuthException.verificationCodeExpired()
        if (reset.attempt?.rejected == true) {
            throw EmailAuthException.verificationCodeExpired()
        }
        if (savedCode != reset.code) {
            reset.codeMismatched = true
            throw EmailAuthException.invalidVerificationCode()
        }
        if (PasswordPolicy.exceedsMaxBytes(reset.newPassword)) rejectTooLongPasswordKeepingCode(reset)
        consumeResetCode(reset)
        changeResetPassword(reset)
    }

    private fun rejectTooLongPasswordKeepingCode(reset: PasswordReset) {
        val member = try {
            findResetMember(reset.email)
        } catch (exception: Exception) {
            consumeVerifiedResetCode(reset)
            throw exception
        }
        if (member != null) throw CommonException.invalidInput(PasswordPolicy.MAX_BYTES_EXCEEDED)
        consumeVerifiedResetCode(reset)
        throw EmailAuthException.invalidEmailOrPassword()
    }

    private fun consumeVerifiedResetCode(reset: PasswordReset) {
        val verifiedCode = reset.savedCode ?: return
        reset.codeConsumed =
            redisVerificationCodeManager.deleteVerificationCodeIfMatches(reset.email, PASSWORD_RESET.name, verifiedCode)
    }

    private fun consumeResetCode(reset: PasswordReset) {
        redisVerificationCodeManager.deleteVerificationCode(reset.email, PASSWORD_RESET.name)
        reset.codeConsumed = true
    }

    private fun findResetMember(email: String): Member? =
        memberRepository.findByEmail(email)?.takeUnless { it.hasPlaceholderEmail }

    private fun changeResetPassword(reset: PasswordReset) {
        val member = findResetMember(reset.email) ?: throw EmailAuthException.invalidEmailOrPassword()

        val encodedPassword = passwordEncoder.encode(reset.newPassword)!!
        member.changePassword(encodedPassword)
        memberRepository.save(member)
        sessionObservationPort.credentialChanged(member.id.value, CredentialChange.PASSWORD_RESET)
    }

    private fun settleResetAttempt(reset: PasswordReset, budget: RedisCallBudget) {
        val attempt = reset.attempt ?: return
        if (reset.codeMismatched) {
            attemptLimiter.fail(attempt, budget)
        }
        if (reset.codeConsumed) {
            attemptLimiter.succeed(attempt, budget)
        }
    }

    fun sendTemporaryPassword(email: String) {
        val issuance = TemporaryPasswordIssuance(email, newBudget())
        try {
            issueTemporaryPassword(issuance)
        } catch (exception: Exception) {
            issuance.reservation?.let { temporaryPasswordLimiter.release(it, issuance.budget) }
            throw exception
        }
        issuance.issuedMemberPk?.let { log.info(TEMPORARY_PASSWORD_ISSUED, it, EmailMasking.mask(email)) }
    }

    private fun issueTemporaryPassword(issuance: TemporaryPasswordIssuance) {
        val delivered = temporaryPasswordIssuer.deliver(issuance) ?: return
        temporaryPasswordIssuer.store(delivered)
        issuance.issuedMemberPk = delivered.memberPk
    }

    private fun newBudget(): RedisCallBudget = RedisCallBudget.of(limitProperties.redisBudget)

    private companion object {
        const val TEMPORARY_PASSWORD_ISSUED = "임시 비밀번호를 발급했습니다: memberPk={}, email={}"
    }
}
