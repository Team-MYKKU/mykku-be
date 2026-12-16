package com.example.mykku.notification.adapter.output.event

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.ConfigurationPropertySources
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.PropertySource
import org.springframework.core.env.StandardEnvironment
import org.springframework.core.env.SystemEnvironmentPropertySource

@DisplayName("커뮤니티 알림 설정 바인딩 - 기본값은 꺼짐·빈 허용 목록이고 compose 환경 변수로 켜며 형식이 틀린 값은 기동을 막지 않는다 (명세 D18)")
class CommunityNotificationPropertiesTest {

    private val runner = ApplicationContextRunner().withUserConfiguration(PropertiesConfiguration::class.java)

    @Test
    fun `설정이 없으면 꺼져 있고 받는 회원 허용 목록이 비어 있다`() {
        val properties = bind(MapPropertySource("empty", emptyMap()))

        assertThat(properties.enabled).isFalse()
        assertThat(properties.receiverAllowlist).isEmpty()
    }

    @Test
    fun `notification community 아래 키로 켜고 받는 회원 PK 목록을 쉼표로 준다`() {
        val overrides = mapOf(
            "notification.community.enabled" to "true",
            "notification.community.receiver-allowlist" to "18, 25"
        )

        val properties = bind(MapPropertySource("overrides", overrides))

        assertThat(properties.enabled).isTrue()
        assertThat(properties.receiverAllowlist).containsExactly("18", "25")
    }

    @Test
    fun `compose가 넘기는 환경 변수 이름으로 켜고 허용 목록을 준다`() {
        withEnvironment(ENABLED_VARIABLE to "true", ALLOWLIST_VARIABLE to "18,25").run { context ->
            val properties = context.getBean(CommunityNotificationProperties::class.java)
            assertThat(properties.enabled).isTrue()
            assertThat(properties.receiverAllowlist).containsExactly("18", "25")
        }
    }

    @Test
    fun `compose 기본값처럼 두 환경 변수가 false와 빈 값이면 꺼져 있고 허용 목록이 비어 있다`() {
        withEnvironment(ENABLED_VARIABLE to "false", ALLOWLIST_VARIABLE to "").run { context ->
            val properties = context.getBean(CommunityNotificationProperties::class.java)
            assertThat(properties.enabled).isFalse()
            assertThat(properties.receiverAllowlist).isEmpty()
        }
    }

    @Test
    fun `형식이 틀린 켜기 값은 기동을 막지 않고 꺼짐으로 둔다`() {
        runner.withPropertyValues("notification.community.enabled=ture").run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context.getBean(CommunityNotificationProperties::class.java).enabled).isFalse()
        }
    }

    @Test
    fun `회원 PK가 아닌 값이 섞인 허용 목록도 기동을 막지 않고 값을 그대로 담아 발행 어댑터가 막게 한다`() {
        val values = arrayOf("notification.community.enabled=true", "notification.community.receiver-allowlist=18,x")

        runner.withPropertyValues(*values).run { context ->
            assertThat(context).hasNotFailed()
            val properties = context.getBean(CommunityNotificationProperties::class.java)
            assertThat(properties.enabled).isTrue()
            assertThat(properties.receiverAllowlist).containsExactly("18", "x")
        }
    }

    private fun withEnvironment(vararg variables: Pair<String, String>): ApplicationContextRunner =
        runner.withInitializer { context ->
            val source = SystemEnvironmentPropertySource(
                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                variables.toMap<String, Any>()
            )
            context.environment.propertySources.addFirst(source)
        }

    private fun bind(source: PropertySource<*>): CommunityNotificationProperties =
        Binder(ConfigurationPropertySources.from(source).filterNotNull())
            .bind("notification.community", CommunityNotificationProperties::class.java)
            .orElseGet { CommunityNotificationProperties() }

    @Configuration
    @EnableConfigurationProperties(CommunityNotificationProperties::class)
    class PropertiesConfiguration

    private companion object {
        const val ENABLED_VARIABLE = "NOTIFICATION_COMMUNITY_ENABLED"
        const val ALLOWLIST_VARIABLE = "NOTIFICATION_COMMUNITY_RECEIVERALLOWLIST"
    }
}
