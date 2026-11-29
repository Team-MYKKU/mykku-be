package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.adapter.output.persistence.MemberAuthAdapter
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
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

@DisplayName("모바일 로그인 - 동시 첫 로그인 경합 결과 (BUG-01 현재 동작, 조회 뒤 장벽으로 결정적)")
class MobileLoginConcurrentFirstLoginTest : OauthLoginTestSupport() {

    @Autowired
    private lateinit var memberAuthAdapter: MemberAuthAdapter

    @Autowired
    private lateinit var tokenProvider: TokenProvider

    private lateinit var memberRepository: MemberRepository
    private val requests: ExecutorService = Executors.newFixedThreadPool(PARTIES)

    @BeforeEach
    fun holdLookupsUntilBothRequestsLookedUp() {
        memberRepository = ReflectionTestUtils.getField(memberAuthAdapter, REPOSITORY_FIELD) as MemberRepository
        ReflectionTestUtils.setField(memberAuthAdapter, REPOSITORY_FIELD, LookupBarrier(memberRepository))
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
    fun `같은 신규 계정의 두 요청이 모두 조회를 마친 뒤 가입하면 둘 다 신규 회원 200이고 회원 행이 둘 생긴다`() {
        fillConnectionPool(PARTIES * 2)
        val body = OauthProviderFixtures.upstreamBody(SocialProvider.GOOGLE, SOCIAL_ID, "race@gmail.com")
        bindMockServer().expectUpstream(
            SocialProvider.GOOGLE, withSuccess(body, MediaType.APPLICATION_JSON), ExpectedCount.times(PARTIES)
        )

        val responses = List(PARTIES) { submitLogin() }.map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }

        assertThat(responses.map { it.statusCode }).containsExactly(200, 200)
        assertThat(responses.map { it.path<Boolean>("data.isExistingUser") }).containsExactly(false, false)
        val created = memberJpaRepository.findAll().filter { it.socialId == SOCIAL_ID }.map { it.id }
        assertThat(created).hasSize(PARTIES)
        assertThat(responses.map { tokenProvider.getMemberIdFromToken(it.path("data.accessToken")) })
            .containsExactlyInAnyOrderElementsOf(created)
    }

    private fun submitLogin(): CompletableFuture<Response> = CompletableFuture.supplyAsync(
        { login(SocialProvider.GOOGLE, OauthProviderFixtures.ACCESS_TOKEN) }, requests
    )

    private class LookupBarrier(private val delegate: MemberRepository) : MemberRepository by delegate {

        private val barrier = CyclicBarrier(PARTIES)

        override fun findByProviderAndSocialId(provider: SocialProvider, socialId: String): Member? {
            val found = delegate.findByProviderAndSocialId(provider, socialId)
            barrier.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            return found
        }
    }

    private companion object {
        const val PARTIES = 2
        const val TIMEOUT_SECONDS = 20L
        const val SOCIAL_ID = "74001"
        const val REPOSITORY_FIELD = "memberRepository"
    }
}
