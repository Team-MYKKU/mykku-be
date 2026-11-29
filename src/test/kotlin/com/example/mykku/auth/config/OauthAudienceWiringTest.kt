package com.example.mykku.auth.config

import com.example.mykku.auth.adapter.output.oauth.audience.OauthAudienceGuard
import com.example.mykku.auth.adapter.output.oauth.audience.OauthAudienceVerifier
import com.example.mykku.auth.adapter.output.oauth.client.NaverOauthClient
import com.example.mykku.auth.support.OauthAudienceTestSupport
import com.example.mykku.common.logging.MdcTaskDecorator
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.test.util.ReflectionTestUtils
import java.net.http.HttpClient
import java.time.Duration

@DisplayName("OAuth 발급 대상 검사 배선 - 공유 컨텍스트 기본값은 검사 없음, 확인 호출은 OAuth RestClient 빈과 다른 짧은 타임아웃 클라이언트 (SEC-02)")
class OauthAudienceWiringTest : OauthAudienceTestSupport() {

    @Autowired
    private lateinit var verifier: OauthAudienceVerifier

    @Test
    fun `테스트 설정에는 oauth audience 키가 없어 세 제공자 모두 빈 목록과 enforce false다`() {
        val lists = listOf(
            audienceProperties.google.allowedClientIds,
            audienceProperties.kakao.allowedAppIds,
            audienceProperties.apple.allowedAudiences
        )
        val enforceFlags = with(audienceProperties) { listOf(google.enforce, kakao.enforce, apple.enforce) }

        assertThat(lists).allMatch { it.isEmpty() }
        assertThat(enforceFlags).containsOnly(false)
    }

    @Test
    fun `Google·Kakao·Apple 클라이언트는 검사 빈을 받고 Naver 클라이언트는 검사를 두지 않는다`() {
        val (google, kakao, naver, apple) = oauthClients()
        val guards = listOf(google, kakao, apple).map { ReflectionTestUtils.getField(it, "audienceGuard") }
        val naverFieldTypes = NaverOauthClient::class.java.declaredFields.map { it.type }

        assertThat(guards).allMatch { it === verifier }
        assertThat(naver).isInstanceOf(NaverOauthClient::class.java)
        assertThat(naverFieldTypes).doesNotContain(OauthAudienceGuard::class.java)
    }

    @Test
    fun `확인 호출 클라이언트는 OAuth RestClient 빈이 아니고 연결 3초·읽기 5초 요청 팩토리를 쓴다`() {
        val factory = lookupRequestFactory() as JdkClientHttpRequestFactory
        val httpClient = ReflectionTestUtils.getField(factory, "httpClient") as HttpClient

        assertThat(ReflectionTestUtils.getField(audienceLookup, LOOKUP_CLIENT_FIELD)).isNotSameAs(restClient)
        assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(Duration.ofSeconds(5))
        assertThat(httpClient.connectTimeout()).contains(Duration.ofSeconds(3))
        assertThat(httpClient.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER)
    }

    @Test
    fun `공유 컨텍스트의 관찰 실행기는 스레드 2·큐 100·MdcTaskDecorator다`() {
        val sizes = listOf(observer.corePoolSize, observer.maxPoolSize, observer.queueCapacity)

        assertThat(sizes).containsExactly(2, 2, 100)
        assertThat(ReflectionTestUtils.getField(observer, "taskDecorator")).isSameAs(MdcTaskDecorator)
    }
}
