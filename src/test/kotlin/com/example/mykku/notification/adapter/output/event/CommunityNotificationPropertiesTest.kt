package com.example.mykku.notification.adapter.output.event

import ch.qos.logback.classic.Level
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.notification.application.event.CommunityNotificationEvent
import com.example.mykku.notification.application.event.FeedLikedEvent
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.ConfigurationPropertySources
import org.springframework.boot.test.context.assertj.AssertableApplicationContext
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.context.event.EventListener
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.PropertySource
import org.springframework.core.env.StandardEnvironment
import org.springframework.core.env.SystemEnvironmentPropertySource

@DisplayName("커뮤니티 알림 설정 바인딩 - 기본값은 꺼짐·빈 허용 목록이고 compose 환경 변수로 켜며 형식이 틀린 값은 기동을 막지 않는다 (명세 D18)")
class CommunityNotificationPropertiesTest {

    private val runner = ApplicationContextRunner().withUserConfiguration(PropertiesConfiguration::class.java)

    private val adapterRunner = ApplicationContextRunner().withUserConfiguration(AdapterConfiguration::class.java)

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

    @Test
    fun `허용 목록이 인덱스 1부터 와 묶이지 않으면 켜져 있어도 아무에게도 발행하지 않고 WARN 한 줄을 남긴다`() {
        val values = arrayOf("notification.community.enabled=true", "notification.community.receiver-allowlist[1]=18")

        val warnings = warningsWhile { adapterRunner.withPropertyValues(*values).run { assertPublishesTo(it) } }

        assertThat(warnings).singleElement().asString().startsWith(UNBOUND_WARNING).contains("[1]")
    }

    @Test
    fun `허용 목록 환경 변수가 _1부터 와 묶이지 않으면 켜져 있어도 아무에게도 발행하지 않고 WARN 한 줄을 남긴다`() {
        val environment = withEnvironment(adapterRunner, ENABLED_VARIABLE to "true", "${ALLOWLIST_VARIABLE}_1" to "18")

        val warnings = warningsWhile { environment.run { assertPublishesTo(it) } }

        assertThat(warnings).singleElement().asString().startsWith(UNBOUND_WARNING).contains("[1]")
    }

    @Test
    fun `compose 기본값처럼 허용 목록이 빈 값이면 켜졌을 때 모든 받는 회원에게 발행하고 WARN이 없다`() {
        val environment = withEnvironment(adapterRunner, ENABLED_VARIABLE to "true", ALLOWLIST_VARIABLE to "")

        val warnings = warningsWhile { environment.run { assertPublishesTo(it, ALLOWED_ID, OUTSIDER_ID) } }

        assertThat(warnings).isEmpty()
    }

    @Test
    fun `허용 목록 환경 변수 18,25로 켜면 목록 안 회원에게만 발행하고 WARN이 없다`() {
        val environment = withEnvironment(adapterRunner, ENABLED_VARIABLE to "true", ALLOWLIST_VARIABLE to "18,25")

        val warnings = warningsWhile { environment.run { assertPublishesTo(it, ALLOWED_ID) } }

        assertThat(warnings).isEmpty()
    }

    @Test
    fun `회원 PK가 아닌 값이 섞인 허용 목록 18,x로 켜면 아무에게도 발행하지 않고 WARN 한 줄을 남긴다`() {
        val environment = withEnvironment(adapterRunner, ENABLED_VARIABLE to "true", ALLOWLIST_VARIABLE to "18,x")

        val warnings = warningsWhile { environment.run { assertPublishesTo(it) } }

        assertThat(warnings).singleElement().asString().contains("invalidEntries=[x]")
    }

    private fun assertPublishesTo(context: AssertableApplicationContext, vararg receivers: Long) {
        assertThat(context).hasNotFailed()
        assertThat(context.getBean(CommunityNotificationProperties::class.java).enabled).isTrue()
        val adapter = context.getBean(NotificationEventPublisherAdapter::class.java)
        listOf(ALLOWED_ID, OUTSIDER_ID).forEach { adapter.publish(FeedLikedEvent(
            FEED_ID, it, SENDER_ID, "덕후", contentVisibility = ContentVisibility.PUBLIC
        )) }
        val published = context.getBean(RecordingListener::class.java).events.map { it.feedAuthorPk }
        assertThat(published).containsExactly(*receivers.toTypedArray())
    }

    private fun warningsWhile(action: () -> Unit): List<String> =
        LogCapture(NotificationEventPublisherAdapter::class.java).use { capture ->
            action()
            capture.messages(Level.WARN)
        }

    private fun withEnvironment(vararg variables: Pair<String, String>): ApplicationContextRunner =
        withEnvironment(runner, *variables)

    private fun withEnvironment(
        base: ApplicationContextRunner,
        vararg variables: Pair<String, String>
    ): ApplicationContextRunner =
        base.withInitializer { context ->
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

    @Configuration
    @EnableConfigurationProperties(CommunityNotificationProperties::class)
    @Import(NotificationEventPublisherAdapter::class)
    class AdapterConfiguration {

        @Bean
        fun recordingListener(): RecordingListener = RecordingListener()
    }

    class RecordingListener {
        val events = mutableListOf<CommunityNotificationEvent>()

        @EventListener
        fun record(event: CommunityNotificationEvent) {
            events.add(event)
        }
    }

    private companion object {
        const val ENABLED_VARIABLE = "NOTIFICATION_COMMUNITY_ENABLED"
        const val ALLOWLIST_VARIABLE = "NOTIFICATION_COMMUNITY_RECEIVERALLOWLIST"
        const val UNBOUND_WARNING =
            "커뮤니티 알림 받는 회원 허용 목록을 묶지 못해 켜져 있어도 발행하지 않습니다: key=notification.community.receiver-allowlist"
        const val FEED_ID = 42L
        const val SENDER_ID = 9L
        const val ALLOWED_ID = 18L
        const val OUTSIDER_ID = 99L
    }
}
