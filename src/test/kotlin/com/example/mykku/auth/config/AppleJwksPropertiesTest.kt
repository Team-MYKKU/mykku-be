package com.example.mykku.auth.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean
import org.springframework.boot.context.properties.bind.Bindable
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource
import org.springframework.core.io.ClassPathResource
import java.time.Duration

@DisplayName("Apple JWKS 설정 - 모르는 kid 재조회 간격 기본 30초(단위 없는 값은 초), 퇴역 키 거절 기준 G 기본 7일(단위 없는 값은 일), 0 이하면 기본값 (SEC-17)")
class AppleJwksPropertiesTest {

    @Test
    fun `기본 재조회 간격은 30초이고 기본 G는 7일이다`() {
        assertThat(AppleJwksProperties().effectiveUnknownKidRefetchInterval()).isEqualTo(Duration.ofSeconds(30))
        assertThat(AppleJwksProperties().effectiveRetiredKeyRejectAfter()).isEqualTo(Duration.ofDays(7))
    }

    @Test
    fun `재조회 간격은 oauth apple-jwks unknown-kid-refetch-interval로 바꾸고 단위 없는 숫자는 초로 읽는다`() {
        assertThat(bind(INTERVAL_KEY, "10").effectiveUnknownKidRefetchInterval()).isEqualTo(Duration.ofSeconds(10))
        assertThat(bind(INTERVAL_KEY, "1m").effectiveUnknownKidRefetchInterval()).isEqualTo(Duration.ofMinutes(1))
    }

    @Test
    fun `G는 oauth apple-jwks retired-key-reject-after로 바꾸고 단위 없는 숫자는 일로 읽는다`() {
        assertThat(bind(REJECT_AFTER_KEY, "10").effectiveRetiredKeyRejectAfter()).isEqualTo(Duration.ofDays(10))
        assertThat(bind(REJECT_AFTER_KEY, "36h").effectiveRetiredKeyRejectAfter()).isEqualTo(Duration.ofHours(36))
    }

    @Test
    fun `0 이하 값은 기동을 막지 않고 기본 30초와 7일을 쓴다`() {
        assertThat(bind(INTERVAL_KEY, "0").effectiveUnknownKidRefetchInterval()).isEqualTo(Duration.ofSeconds(30))
        assertThat(bind(INTERVAL_KEY, "-1s").effectiveUnknownKidRefetchInterval()).isEqualTo(Duration.ofSeconds(30))
        assertThat(bind(REJECT_AFTER_KEY, "0").effectiveRetiredKeyRejectAfter()).isEqualTo(Duration.ofDays(7))
        assertThat(bind(REJECT_AFTER_KEY, "-1d").effectiveRetiredKeyRejectAfter()).isEqualTo(Duration.ofDays(7))
    }

    @Test
    fun `dev 설정은 재조회 간격 30초와 G 7일을 적어 둔다`() {
        val devProfile =
            YamlPropertiesFactoryBean().apply { setResources(ClassPathResource("application-dev.yml")) }.getObject()!!
        val values = devProfile.entries
            .filter { (key, _) -> key.toString().startsWith("oauth.apple-jwks.") }
            .associate { (key, value) -> key.toString() to value.toString() }

        val bound = bindAll(values)

        assertThat(values.keys).containsExactlyInAnyOrder(INTERVAL_KEY, REJECT_AFTER_KEY)
        assertThat(bound.effectiveUnknownKidRefetchInterval()).isEqualTo(Duration.ofSeconds(30))
        assertThat(bound.effectiveRetiredKeyRejectAfter()).isEqualTo(Duration.ofDays(7))
    }

    private fun bind(key: String, value: String): AppleJwksProperties = bindAll(mapOf(key to value))

    private fun bindAll(values: Map<String, String>): AppleJwksProperties {
        val source = MapConfigurationPropertySource(values)
        return Binder(source).bind("oauth.apple-jwks", Bindable.of(AppleJwksProperties::class.java)).get()
    }

    private companion object {
        const val INTERVAL_KEY = "oauth.apple-jwks.unknown-kid-refetch-interval"
        const val REJECT_AFTER_KEY = "oauth.apple-jwks.retired-key-reject-after"
    }
}
