package com.example.mykku.auth.adapter.input.web

import com.example.mykku.achievement.adapter.output.persistence.repository.MemberActivityCountJpaRepository
import com.example.mykku.achievement.domain.TitleThreshold
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.auth.adapter.output.member.MemberAuthAdapter
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@DisplayName("모바일 로그인 - 같은 소셜 계정의 동시 첫 로그인 경합 (BUG-01, 두 요청의 첫 조회 뒤 장벽으로 결정적)")
class MobileLoginConcurrentFirstLoginTest : OauthLoginTestSupport() {

    @Autowired
    private lateinit var memberAuthAdapter: MemberAuthAdapter

    @Autowired
    private lateinit var tokenProvider: TokenProvider

    @Autowired
    private lateinit var memberActivityCountJpaRepository: MemberActivityCountJpaRepository

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    private lateinit var memberRepository: MemberRepository
    private val requests: ExecutorService = Executors.newFixedThreadPool(PARTIES)

    @BeforeEach
    fun holdFirstLookupsUntilBothRequestsLookedUp() {
        memberRepository = ReflectionTestUtils.getField(memberAuthAdapter, REPOSITORY_FIELD) as MemberRepository
        ReflectionTestUtils.setField(memberAuthAdapter, REPOSITORY_FIELD, FirstLookupsBarrier(memberRepository))
    }

    @AfterEach
    fun releaseLookupBarrier() {
        try {
            ReflectionTestUtils.setField(memberAuthAdapter, REPOSITORY_FIELD, memberRepository)
        } finally {
            requests.shutdownNow()
        }
    }

    @Test
    fun `같은 신규 계정의 두 요청이 모두 조회를 마친 뒤 가입해도 둘 다 같은 회원으로 200이고 회원 행과 FIRST_LOGIN은 하나다`() {
        val firstMeeting = roleJpaRepository.save(RoleJpaEntity(name = FIRST_MEETING, description = "첫 로그인"))
        fillConnectionPool(PARTIES * 2)
        val body = OauthProviderFixtures.upstreamBody(SocialProvider.GOOGLE, SOCIAL_ID, "race@gmail.com")
        bindMockServer().expectUpstream(
            SocialProvider.GOOGLE, withSuccess(body, MediaType.APPLICATION_JSON), ExpectedCount.times(PARTIES)
        )

        val responses = List(PARTIES) { submitLogin() }.map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }

        assertBothLoggedInAsNewMembers(responses)
        val created = memberJpaRepository.findAll().filter { it.socialId == SOCIAL_ID }.map { it.id }
        assertThat(created).hasSize(1)
        assertThat(responses.map { tokenProvider.getMemberIdFromToken(it.path("data.accessToken")) })
            .containsExactly(created.single(), created.single())
        assertFirstLoginRecordedOnce(created.single(), firstMeeting.id!!)
    }

    private fun assertBothLoggedInAsNewMembers(responses: List<Response>) {
        assertThat(responses.map { it.statusCode }).containsExactly(200, 200)
        assertThat(responses.map { it.path<String>("message") }).containsExactly(LOGIN_SUCCESS, LOGIN_SUCCESS)
        assertThat(responses.map { it.path<Boolean>("data.isExistingUser") }).containsExactly(false, false)
        assertThat(responses.map { it.path<String?>("data.member.memberId") }).containsExactly(null, null)
    }

    private fun assertFirstLoginRecordedOnce(memberPk: Long, firstMeetingId: Long) {
        val firstLogin = memberActivityCountJpaRepository.findByMemberIdAndActivityType(memberPk, FIRST_LOGIN)
        assertThat(firstLogin?.count).isEqualTo(1L)
        assertThat(memberActivityCountJpaRepository.findAll().map { it.memberId to it.activityType })
            .containsExactly(memberPk to FIRST_LOGIN)
        assertThat(memberRoleJpaRepository.findByMemberIdWithRole(memberPk).map { it.role.id })
            .containsExactly(firstMeetingId)
    }

    private fun submitLogin(): CompletableFuture<Response> = CompletableFuture.supplyAsync(
        { login(SocialProvider.GOOGLE, OauthProviderFixtures.ACCESS_TOKEN) }, requests
    )

    private class FirstLookupsBarrier(private val delegate: MemberRepository) : MemberRepository by delegate {

        private val barrier = CyclicBarrier(PARTIES)
        private val lookups = AtomicInteger()

        override fun findByProviderAndSocialId(provider: SocialProvider, socialId: String): Member? {
            val found = delegate.findByProviderAndSocialId(provider, socialId)
            if (lookups.incrementAndGet() <= PARTIES) barrier.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            return found
        }
    }

    private companion object {
        const val PARTIES = 2
        const val TIMEOUT_SECONDS = 20L
        const val SOCIAL_ID = "74001"
        const val REPOSITORY_FIELD = "memberRepository"
        const val LOGIN_SUCCESS = "로그인 성공"
        val FIRST_LOGIN = ActivityType.FIRST_LOGIN
        val FIRST_MEETING = TitleThreshold.FIRST_MEETING.roleName
    }
}
