package com.example.mykku.auth.application.usecase

import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.auth.adapter.output.member.MemberAuthAdapter
import com.example.mykku.auth.application.dto.LoginResult
import com.example.mykku.auth.application.dto.MemberInfoResult
import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.auth.application.port.output.MemberAuthPort
import com.example.mykku.auth.application.port.output.SessionObservationPort
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.Mockito.lenient
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.dao.CannotAcquireLockException
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.DuplicateKeyException
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.TransactionStatus
import org.springframework.transaction.support.SimpleTransactionStatus
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("SocialMemberLoginService 회원 조회·생성과 LoginResult 조립 단위 테스트")
class SocialMemberLoginServiceTest {

    @Mock
    private lateinit var memberAuthPort: MemberAuthPort

    @Mock
    private lateinit var tokenProvider: TokenProvider

    @Mock
    private lateinit var sessionObservationPort: SessionObservationPort

    @Mock
    private lateinit var memberRepository: MemberRepository

    @Mock
    private lateinit var activityEventPublisher: ActivityEventPublisher

    private val transactionManager = RecordingTransactionManager()

    private val service: SocialMemberLoginService by lazy {
        SocialMemberLoginService(memberAuthPort, tokenProvider, sessionObservationPort, transactionManager)
    }

    private val serviceOverAdapter: SocialMemberLoginService by lazy {
        val adapter = MemberAuthAdapter(memberRepository, activityEventPublisher)
        SocialMemberLoginService(adapter, tokenProvider, sessionObservationPort, transactionManager)
    }

    @Test
    fun `기존 회원은 저장된 이메일이 아니라 이번 제공자 이메일과 isExistingUser true로 조립하고 가입을 시도하지 않는다`() {
        val stored = member(email = "stored@example.com")
        whenever(memberAuthPort.findBySocialAccount(MEMBER_INFO)).thenReturn(stored)
        whenever(tokenProvider.createLoginResult(stored, PROVIDER_EMAIL, true)).thenReturn(LOGIN_RESULT)

        val result = service.loginOrSignUp(MEMBER_INFO)

        assertThat(result).isSameAs(LOGIN_RESULT)
        verify(memberAuthPort, never()).signUp(any())
    }

    @Test
    fun `신규 회원은 제공자 이메일과 isExistingUser false로 조립한다`() {
        val created = member(email = PROVIDER_EMAIL)
        whenever(memberAuthPort.findBySocialAccount(MEMBER_INFO)).thenReturn(null)
        whenever(memberAuthPort.signUp(MEMBER_INFO)).thenReturn(created)
        whenever(tokenProvider.createLoginResult(created, PROVIDER_EMAIL, false)).thenReturn(LOGIN_RESULT)

        assertThat(service.loginOrSignUp(MEMBER_INFO)).isSameAs(LOGIN_RESULT)
    }

    @Test
    fun `회원 조회가 실패하면 가입·토큰 조립 없이 예외를 그대로 전달한다`() {
        val failure = IllegalStateException("duplicate rows")
        whenever(memberAuthPort.findBySocialAccount(MEMBER_INFO)).thenThrow(failure)

        val thrown = assertThrows<IllegalStateException> { service.loginOrSignUp(MEMBER_INFO) }

        assertThat(thrown).isSameAs(failure)
        verify(tokenProvider, never()).createLoginResult(any(), any(), any())
        verify(memberAuthPort, never()).signUp(any())
    }

    @Test
    fun `가입이 UNIQUE 위반이면 그 트랜잭션을 무르고 새(REQUIRES_NEW) 트랜잭션에서 다시 읽은 회원으로 isExistingUser false를 조립한다`() {
        val winner = member(email = PROVIDER_EMAIL)
        whenever(memberAuthPort.findBySocialAccount(MEMBER_INFO))
            .thenAnswer { recorded("findBySocialAccount", null) }
            .thenAnswer { recorded("findBySocialAccount", winner) }
        whenever(memberAuthPort.signUp(MEMBER_INFO)).thenAnswer { recorded("signUp", DUPLICATE) }
        whenever(tokenProvider.createLoginResult(winner, PROVIDER_EMAIL, false)).thenReturn(LOGIN_RESULT)

        assertThat(service.loginOrSignUp(MEMBER_INFO)).isSameAs(LOGIN_RESULT)

        verify(sessionObservationPort).sessionStarted(winner.id.value, LOGIN_RESULT.accessToken, "r")
        assertThat(transactionManager.events).containsExactly(
            "begin", "findBySocialAccount", "signUp", "rollback", "begin", "findBySocialAccount", "commit"
        )
        assertThat(transactionManager.propagations).containsOnly(TransactionDefinition.PROPAGATION_REQUIRES_NEW)
    }

    @Test
    fun `가입이 교착으로 실패해도 다시 읽은 회원이 있으면 그 회원으로 isExistingUser false를 조립한다 (BUG-01)`() {
        val winner = member(email = PROVIDER_EMAIL)
        whenever(memberAuthPort.findBySocialAccount(MEMBER_INFO)).thenReturn(null, winner)
        whenever(memberAuthPort.signUp(MEMBER_INFO)).thenThrow(CannotAcquireLockException("deadlock"))
        whenever(tokenProvider.createLoginResult(winner, PROVIDER_EMAIL, false)).thenReturn(LOGIN_RESULT)

        assertThat(service.loginOrSignUp(MEMBER_INFO)).isSameAs(LOGIN_RESULT)
    }

    @Test
    fun `UNIQUE 위반 뒤 다시 읽어도 회원이 없으면 토큰을 조립하지 않고 원래 예외를 그대로 전달한다 (BUG-01)`() {
        val failure = DataIntegrityViolationException("data too long")
        whenever(memberAuthPort.findBySocialAccount(MEMBER_INFO)).thenReturn(null)
        whenever(memberAuthPort.signUp(MEMBER_INFO)).thenThrow(failure)

        val thrown = assertThrows<DataIntegrityViolationException> { service.loginOrSignUp(MEMBER_INFO) }

        assertThat(thrown).isSameAs(failure)
        verify(memberAuthPort, times(2)).findBySocialAccount(MEMBER_INFO)
        verify(tokenProvider, never()).createLoginResult(any(), any(), any())
        verify(sessionObservationPort, never()).sessionStarted(any(), any(), any())
    }

    @Test
    fun `경합이 아닌 DB 실패는 다시 읽지 않고 그대로 전달한다 (BUG-01)`() {
        val failure = DataAccessResourceFailureException("connection lost")
        whenever(memberAuthPort.findBySocialAccount(MEMBER_INFO)).thenReturn(null)
        whenever(memberAuthPort.signUp(MEMBER_INFO)).thenThrow(failure)

        val thrown = assertThrows<DataAccessResourceFailureException> { service.loginOrSignUp(MEMBER_INFO) }

        assertThat(thrown).isSameAs(failure)
        verify(memberAuthPort).findBySocialAccount(MEMBER_INFO)
        assertThat(transactionManager.events).containsExactly("begin", "rollback")
    }

    @Test
    fun `실제 어댑터에서 회원 INSERT가 UNIQUE 위반이면 FIRST_LOGIN 없이 다시 읽은 회원으로 isExistingUser false다 (교차 리뷰 #9)`() {
        val winner = member(email = PROVIDER_EMAIL)
        whenever(memberRepository.findByProviderAndSocialId(SocialProvider.GOOGLE, SOCIAL_ID)).thenReturn(null, winner)
        whenever(memberRepository.save(any())).thenThrow(DuplicateKeyException("Duplicate entry"))
        whenever(tokenProvider.createLoginResult(winner, PROVIDER_EMAIL, false)).thenReturn(LOGIN_RESULT)

        assertThat(serviceOverAdapter.loginOrSignUp(MEMBER_INFO)).isSameAs(LOGIN_RESULT)

        verify(activityEventPublisher, never()).publish(any())
        assertThat(transactionManager.events).containsExactly("begin", "rollback", "begin", "commit")
    }

    @Test
    fun `기존 회원 조회가 잠금 대기 초과면 다시 읽지 않고 그 예외를 전달해 isExistingUser false 응답이 없다 (교차 리뷰 #9)`() {
        val existing = member(email = "stored@example.com")
        whenever(memberRepository.findByProviderAndSocialId(SocialProvider.GOOGLE, SOCIAL_ID))
            .thenThrow(CannotAcquireLockException("lock wait timeout")).thenReturn(existing)
        lenient().`when`(tokenProvider.createLoginResult(existing, PROVIDER_EMAIL, false)).thenReturn(LOGIN_RESULT)

        assertThrows<CannotAcquireLockException> { serviceOverAdapter.loginOrSignUp(MEMBER_INFO) }

        verify(memberRepository).findByProviderAndSocialId(SocialProvider.GOOGLE, SOCIAL_ID)
        verify(memberRepository, never()).save(any())
        assertThat(transactionManager.events).containsExactly("begin", "rollback")
    }

    @Test
    fun `기존 회원의 세션 생성이 교착이면 다시 읽지 않고 그 예외를 전달해 isExistingUser false 응답이 없다 (교차 리뷰 #9)`() {
        val existing = member(email = "stored@example.com")
        whenever(memberRepository.findByProviderAndSocialId(SocialProvider.GOOGLE, SOCIAL_ID)).thenReturn(existing)
        whenever(tokenProvider.createLoginResult(existing, PROVIDER_EMAIL, true))
            .thenThrow(CannotAcquireLockException("deadlock"))
        lenient().`when`(tokenProvider.createLoginResult(existing, PROVIDER_EMAIL, false)).thenReturn(LOGIN_RESULT)

        assertThrows<CannotAcquireLockException> { serviceOverAdapter.loginOrSignUp(MEMBER_INFO) }

        verify(memberRepository).findByProviderAndSocialId(SocialProvider.GOOGLE, SOCIAL_ID)
        assertThat(transactionManager.events).containsExactly("begin", "rollback")
    }

    private fun recorded(event: String, result: Any?): Any? {
        transactionManager.events.add(event)
        if (result is Throwable) throw result
        return result
    }

    private fun member(email: String): Member = Member.reconstitute(
        id = 42L,
        memberId = "member42",
        nickname = "닉네임",
        roleId = null,
        profileImage = "https://cdn.example.com/stored.png",
        provider = SocialProvider.GOOGLE,
        socialId = "google-42",
        email = email,
        password = null,
        emailVerified = true,
        createdAt = LocalDateTime.of(2026, 11, 29, 0, 0)
    )

    private class RecordingTransactionManager : PlatformTransactionManager {

        val events = mutableListOf<String>()
        val propagations = mutableListOf<Int?>()

        override fun getTransaction(definition: TransactionDefinition?): TransactionStatus {
            events.add("begin")
            propagations.add(definition?.propagationBehavior)
            return SimpleTransactionStatus()
        }

        override fun commit(status: TransactionStatus) {
            events.add("commit")
        }

        override fun rollback(status: TransactionStatus) {
            events.add("rollback")
        }
    }

    private companion object {
        const val PROVIDER_EMAIL = "fresh@gmail.com"
        const val SOCIAL_ID = "google-42"
        val DUPLICATE = DataIntegrityViolationException("duplicate")
        val MEMBER_INFO = OAuthMemberInfo("", SocialProvider.GOOGLE, SOCIAL_ID, PROVIDER_EMAIL)
        val LOGIN_RESULT = LoginResult(
            accessToken = "a",
            refreshToken = "r",
            accessTokenExpiresIn = 1L,
            refreshTokenExpiresIn = 2L,
            member = MemberInfoResult("member42", PROVIDER_EMAIL, "닉네임", "https://cdn.example.com/stored.png"),
            isExistingUser = true,
            isProfileComplete = true
        )
    }
}
