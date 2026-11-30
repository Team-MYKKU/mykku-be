package com.example.mykku.auth.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.bind.Bindable
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource
import java.time.Duration

@DisplayName("Apple JWKS 퇴역 관측 설정 - 기준 시간 G 기본 7일, 단위 없는 값은 일, 0 이하면 기본값 (SEC-17)")
class AppleJwksPropertiesTest {

    @Test
    fun `기본 G는 7일이다`() {
        assertThat(AppleJwksProperties().effectiveRetiredKeyWarnAfter()).isEqualTo(Duration.ofDays(7))
    }

    @Test
    fun `G는 oauth apple-jwks retired-key-warn-after로 바꾸고 단위 없는 숫자는 일로 읽는다`() {
        assertThat(bind("10").effectiveRetiredKeyWarnAfter()).isEqualTo(Duration.ofDays(10))
        assertThat(bind("36h").effectiveRetiredKeyWarnAfter()).isEqualTo(Duration.ofHours(36))
    }

    @Test
    fun `0 이하 G는 기동을 막지 않고 기본 7일을 쓴다`() {
        assertThat(bind("0").effectiveRetiredKeyWarnAfter()).isEqualTo(Duration.ofDays(7))
        assertThat(bind("-1d").effectiveRetiredKeyWarnAfter()).isEqualTo(Duration.ofDays(7))
    }

    private fun bind(value: String): AppleJwksProperties {
        val source = MapConfigurationPropertySource(mapOf("oauth.apple-jwks.retired-key-warn-after" to value))
        return Binder(source).bind("oauth.apple-jwks", Bindable.of(AppleJwksProperties::class.java)).get()
    }
}
