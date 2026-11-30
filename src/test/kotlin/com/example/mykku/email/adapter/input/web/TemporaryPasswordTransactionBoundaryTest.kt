package com.example.mykku.email.adapter.input.web

import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.email.EmailAuthService
import com.example.mykku.email.TemporaryPasswordIssuer
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendTemporaryPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.exception.EmailAuthErrorCode.EMAIL_SEND_FAILED
import com.example.mykku.email.exception.EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD
import com.example.mykku.email.tool.EmailSender
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor
import org.springframework.test.util.AopTestUtils
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.web.context.request.ServletWebRequest
import java.util.concurrent.CopyOnWriteArrayList

@DisplayName("임시 비밀번호 - 메일은 트랜잭션 밖에서 보내고 보낸 뒤 짧은 트랜잭션에서 저장한다 (BUG-08)")
class TemporaryPasswordTransactionBoundaryTest : EmailAuthConnectionTestSupport() {

    @Autowired
    private lateinit var temporaryPasswordIssuer: TemporaryPasswordIssuer

    @Autowired
    private lateinit var emailAuthService: EmailAuthService

    @Autowired
    private lateinit var openEntityManagerInViewInterceptor: OpenEntityManagerInViewInterceptor

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val email = uniqueEmail("temp-boundary")

    private val sendsInTransaction = CopyOnWriteArrayList<Boolean>()

    private val saves = CopyOnWriteArrayList<SaveObservation>()

    @Test
    fun `메일을 보내는 동안 트랜잭션이 없고 비밀번호 저장은 메일을 보낸 뒤 읽기-쓰기 트랜잭션 안에서 한 번 한다`() {
        createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

        val response = withProbes { sendTemporaryPassword(email) }

        assertBody(response, 200, TEMPORARY_BODY)
        assertThat(sendsInTransaction).containsExactly(false)
        assertThat(saves).containsExactly(SaveObservation(transactionActive = true, readOnly = false, mailsSent = 1))
    }

    @Test
    fun `메일 발송이 실패하면(500 EM401) 저장을 부르지 않아 비밀번호가 그대로다`() {
        val member = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)
        recordingEmailSender.failNext()

        val response = withProbes { sendTemporaryPassword(email) }

        response.assertError(EMAIL_SEND_FAILED)
        assertThat(saves).isEmpty()
        assertThat(storedPassword(member)).isEqualTo(member.password)
    }

    @Test
    fun `메일을 보낸 뒤 저장이 실패하면 500 C402이고 메일은 나갔지만 비밀번호는 그대로이며 계정 예약을 되돌린다`() {
        val member = createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)

        val response = withIssuerField(MEMBER_REPOSITORY_FIELD, { FailingSaveRepository(it as MemberRepository) }) {
            sendTemporaryPassword(email)
        }

        response.assertError(CommonErrorCode.INTERNAL_SERVER_ERROR)
        val mailed = recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword
        assertThat(storedPassword(member)).isEqualTo(member.password)
        login(email, mailed).assertError(INVALID_EMAIL_OR_PASSWORD)
        login(email, OLD_PASSWORD).then().statusCode(200)
        assertThat(limitKeys()).isEmpty()
    }

    @Test
    fun `OSIV로 EntityManager를 묶은 스레드에서도 발송 뒤 저장이 실제로 UPDATE되어 메일로 보낸 값과 맞고 role이 그대로다`() {
        val (member, role) = saveMemberWithRole()

        val bound = withOpenEntityManagerInView { emailAuthService.sendTemporaryPassword(email) }

        assertThat(bound).isTrue()
        assertStoredPasswordIsMailed(member)
        assertThat(roleIdOf(member)).isEqualTo(role.id)
    }

    @Test
    fun `EntityManager를 묶지 않은(OSIV 없는) 스레드에서도 발송 뒤 저장이 실제로 UPDATE되어 메일로 보낸 값과 맞고 role이 그대로다`() {
        val (member, role) = saveMemberWithRole()

        assertThat(TransactionSynchronizationManager.hasResource(entityManagerFactory)).isFalse()
        emailAuthService.sendTemporaryPassword(email)

        assertStoredPasswordIsMailed(member)
        assertThat(roleIdOf(member)).isEqualTo(role.id)
    }

    private fun saveMemberWithRole(): Pair<MemberJpaEntity, RoleJpaEntity> {
        val role = roleJpaRepository.save(RoleJpaEntity(name = ROLE_NAME))
        return createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!, role = role) to role
    }

    private fun assertStoredPasswordIsMailed(member: MemberJpaEntity) {
        val mailed = recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword
        val stored = storedPassword(member)
        assertThat(passwordEncoder.matches(mailed, stored)).isTrue()
        assertThat(passwordEncoder.matches(OLD_PASSWORD, stored)).isFalse()
    }

    private fun withOpenEntityManagerInView(call: () -> Unit): Boolean {
        val request = ServletWebRequest(MockHttpServletRequest())
        openEntityManagerInViewInterceptor.preHandle(request)
        try {
            val bound = TransactionSynchronizationManager.hasResource(entityManagerFactory)
            call()
            return bound
        } finally {
            openEntityManagerInViewInterceptor.afterCompletion(request, null)
        }
    }

    private fun <T> withProbes(call: () -> T): T =
        withIssuerField(EMAIL_SENDER_FIELD, { TransactionProbingSender(it as EmailSender, sendsInTransaction) }) {
            withIssuerField(MEMBER_REPOSITORY_FIELD, { SaveProbingRepository(it as MemberRepository) }, call)
        }

    private fun <T> withIssuerField(field: String, wrap: (Any) -> Any, call: () -> T): T {
        val issuer = AopTestUtils.getTargetObject<TemporaryPasswordIssuer>(temporaryPasswordIssuer)
        val original = checkNotNull(ReflectionTestUtils.getField(issuer, field)) { "$field 필드가 없습니다" }
        ReflectionTestUtils.setField(issuer, field, wrap(original))
        try {
            return call()
        } finally {
            ReflectionTestUtils.setField(issuer, field, original)
        }
    }

    private fun roleIdOf(member: MemberJpaEntity): Long? =
        jdbcTemplate.queryForObject(ROLE_ID_QUERY, Long::class.javaObjectType, member.id)

    private data class SaveObservation(val transactionActive: Boolean, val readOnly: Boolean, val mailsSent: Int)

    private class TransactionProbingSender(
        private val delegate: EmailSender,
        private val observed: MutableList<Boolean>
    ) : EmailSender by delegate {
        override fun sendTemporaryPassword(to: String, temporaryPassword: String) {
            observed.add(TransactionSynchronizationManager.isActualTransactionActive())
            delegate.sendTemporaryPassword(to, temporaryPassword)
        }
    }

    private inner class SaveProbingRepository(private val delegate: MemberRepository) : MemberRepository by delegate {
        override fun updatePassword(id: MemberPk, encodedPassword: String): Boolean {
            saves.add(
                SaveObservation(
                    TransactionSynchronizationManager.isActualTransactionActive(),
                    TransactionSynchronizationManager.isCurrentTransactionReadOnly(),
                    recordingEmailSender.sentTemporaryPasswords.size
                )
            )
            return delegate.updatePassword(id, encodedPassword)
        }
    }

    private class FailingSaveRepository(delegate: MemberRepository) : MemberRepository by delegate {
        override fun updatePassword(id: MemberPk, encodedPassword: String): Boolean =
            throw DataAccessResourceFailureException("발송 뒤 저장 실패 주입")
    }

    private companion object {
        const val ROLE_NAME = "임시 비밀번호 경계 칭호"
        const val EMAIL_SENDER_FIELD = "emailSender"
        const val MEMBER_REPOSITORY_FIELD = "memberRepository"
        const val ROLE_ID_QUERY = "SELECT role_id FROM member WHERE id = ?"
    }
}
