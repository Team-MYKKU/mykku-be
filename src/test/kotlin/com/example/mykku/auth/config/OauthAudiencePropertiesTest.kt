package com.example.mykku.auth.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.bind.Bindable
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource
import java.time.Duration

@DisplayName("OAuth 발급 대상 검사 설정 - 기본값은 지금 동작(검사 없음)이고 잘못된 숫자 값으로 기동이 막히지 않는다 (SEC-02)")
class OauthAudiencePropertiesTest {

    @Test
    fun `기본값은 세 제공자 모두 빈 목록과 enforce false, 연결 3초·읽기 5초·예산 50초·관찰 스레드 2·큐 100이다`() {
        val properties = OauthAudienceProperties()

        assertThat(allowLists(properties)).containsExactly(emptyList(), emptyList(), emptyList())
        assertThat(enforceFlags(properties)).containsExactly(false, false, false)
        assertThat(durations(properties)).containsExactly(seconds(3), seconds(5), seconds(50))
        assertThat(pool(properties)).containsExactly(2, 100)
    }

    @Test
    fun `oauth audience 키로 제공자별 목록·enforce·타임아웃·예산·실행기 크기를 바꾼다`() {
        val properties = bind(
            "google.allowed-client-ids" to "$GOOGLE_A,$GOOGLE_B", "google.enforce" to "true",
            "kakao.allowed-app-ids" to "100200", "kakao.enforce" to "true",
            "apple.allowed-audiences" to "com.mykku.app", "apple.enforce" to "true",
            "check-connect-timeout" to "1s", "check-read-timeout" to "1500ms", "enforce-budget" to "30s",
            "observer-threads" to "1", "observer-queue-capacity" to "10"
        )

        assertThat(allowLists(properties))
            .containsExactly(listOf(GOOGLE_A, GOOGLE_B), listOf("100200"), listOf("com.mykku.app"))
        assertThat(enforceFlags(properties)).containsExactly(true, true, true)
        assertThat(durations(properties)).containsExactly(seconds(1), Duration.ofMillis(1500), seconds(30))
        assertThat(pool(properties)).containsExactly(1, 10)
    }

    @Test
    fun `단위 없는 시간 값은 초로 읽는다`() {
        val properties = bind("check-connect-timeout" to "2", "check-read-timeout" to "4", "enforce-budget" to "40")

        assertThat(durations(properties)).containsExactly(seconds(2), seconds(4), seconds(40))
    }

    @Test
    fun `0 이하 타임아웃은 기본값으로, 1 미만 스레드·큐는 1로 써서 기동을 막지 않는다`() {
        val properties = bind(
            "check-connect-timeout" to "0s", "check-read-timeout" to "-5s",
            "observer-threads" to "0", "observer-queue-capacity" to "-1"
        )

        assertThat(durations(properties).take(2)).containsExactly(seconds(3), seconds(5))
        assertThat(pool(properties)).containsExactly(1, 1)
    }

    private fun bind(vararg values: Pair<String, String>): OauthAudienceProperties {
        val source = MapConfigurationPropertySource(values.associate { (key, value) -> "oauth.audience.$key" to value })
        return Binder(source).bind("oauth.audience", Bindable.of(OauthAudienceProperties::class.java)).get()
    }

    private fun allowLists(properties: OauthAudienceProperties): List<List<String>> =
        listOf(properties.google.allowedClientIds, properties.kakao.allowedAppIds, properties.apple.allowedAudiences)

    private fun enforceFlags(properties: OauthAudienceProperties): List<Boolean> =
        listOf(properties.google.enforce, properties.kakao.enforce, properties.apple.enforce)

    private fun durations(properties: OauthAudienceProperties): List<Duration> =
        listOf(properties.effectiveConnectTimeout(), properties.effectiveReadTimeout(), properties.enforceBudget)

    private fun pool(properties: OauthAudienceProperties): List<Int> =
        listOf(properties.effectiveObserverThreads(), properties.effectiveObserverQueueCapacity())

    private fun seconds(value: Long): Duration = Duration.ofSeconds(value)

    private companion object {
        const val GOOGLE_A = "a.apps.googleusercontent.com"
        const val GOOGLE_B = "b.apps.googleusercontent.com"
    }
}
