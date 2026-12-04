package com.example.mykku.config

import ch.qos.logback.classic.Level
import com.example.mykku.notification.adapter.output.push.FcmPushNotificationAdapter
import com.example.mykku.notification.adapter.output.push.NoOpPushNotificationAdapter
import com.example.mykku.notification.application.port.output.FcmTokenRepository
import com.example.mykku.notification.application.port.output.PushNotificationPort
import com.example.mykku.util.LogCapture
import com.google.firebase.FirebaseApp
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.mock
import org.springframework.aop.framework.AopProxyUtils
import org.springframework.aop.support.AopUtils
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration
import org.springframework.boot.test.context.assertj.AssertableApplicationContext
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import java.io.FileNotFoundException
import java.nio.file.Path
import java.util.function.Supplier

@DisplayName("푸시 어댑터 배선 - FirebaseConfig 초기화 뒤 한 팩토리가 FCM·no-op 어댑터 중 정확히 하나를 고른다 (ARCH-15)")
class PushNotificationConfigTest {

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(AsyncConfig::class.java, FirebaseConfig::class.java, PushNotificationConfig::class.java)
        .withConfiguration(AutoConfigurations.of(AopAutoConfiguration::class.java))
        .withBean(FcmTokenRepository::class.java, Supplier { mock<FcmTokenRepository>() })
        .withPropertyValues("firebase.service-account-key-path=")

    @TempDir
    lateinit var tempDir: Path

    @BeforeEach
    fun noFirebaseAppBefore() {
        assertThat(FirebaseApp.getApps()).`as`(LEAK_GUIDE).isEmpty()
    }

    @AfterEach
    fun deleteFirebaseApps() {
        FakeFirebaseCredentials.deleteAllApps()
        assertThat(FirebaseApp.getApps()).`as`(LEAK_GUIDE).isEmpty()
    }

    @Test
    fun `dev 프로필에서 빈 키 경로면 FirebaseConfig WARN 한 줄을 남기고 no-op 어댑터 하나로 정상 기동한다`() {
        val warnings = LogCapture(FirebaseConfig::class.java).use { logs ->
            devContext().run { context ->
                assertThat(context).hasNotFailed()
                assertSingleAdapter(context, NoOpPushNotificationAdapter::class.java)
            }
            logs.messages(Level.WARN)
        }

        assertThat(warnings).hasSize(1)
    }

    @Test
    fun `dev 프로필에서 없는 키 파일 경로면 지금처럼 FileNotFoundException으로 기동이 실패한다`() {
        devContext("firebase.service-account-key-path=${tempDir.resolve("missing.json")}").run { context ->
            assertThat(context).hasFailed()
            assertThat(context.startupFailure).rootCause().isInstanceOf(FileNotFoundException::class.java)
        }
    }

    @Test
    fun `dev 프로필에서 서비스 계정 키면 비동기 프록시인 FCM 어댑터 하나로 정상 기동한다 - 가짜 키라 네트워크 호출 없음`() {
        val keyPath = FakeFirebaseCredentials.writeServiceAccountKey(tempDir)

        devContext("firebase.service-account-key-path=$keyPath").run { context ->
            assertThat(context).hasNotFailed()
            val adapter = assertSingleAdapter(context, FcmPushNotificationAdapter::class.java)
            assertThat(AopUtils.isAopProxy(adapter)).isTrue()
        }
    }

    @Test
    fun `dev 프로필에서 FirebaseApp이 이미 있으면 키 경로를 읽지 않고 그 앱으로 FCM 어댑터 하나를 고른다`() {
        FakeFirebaseCredentials.initializeDefaultApp(tempDir)

        devContext("firebase.service-account-key-path=${tempDir.resolve("missing.json")}").run { context ->
            assertThat(context).hasNotFailed()
            assertSingleAdapter(context, FcmPushNotificationAdapter::class.java)
        }
    }

    @ParameterizedTest(name = "{0} 프로필")
    @ValueSource(strings = ["test", "local"])
    fun `test·local 프로필은 FirebaseConfig가 없어 FirebaseApp이 남아 있어도 no-op 어댑터 하나로 기동한다`(profile: String) {
        FakeFirebaseCredentials.initializeDefaultApp(tempDir)

        contextRunner.withPropertyValues("spring.profiles.active=$profile").run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context).doesNotHaveBean(FirebaseConfig::class.java)
            assertSingleAdapter(context, NoOpPushNotificationAdapter::class.java)
        }
    }

    private fun assertSingleAdapter(context: AssertableApplicationContext, type: Class<*>): PushNotificationPort {
        assertThat(context).hasSingleBean(PushNotificationPort::class.java)
        val adapter = context.getBean(PushNotificationPort::class.java)
        assertThat(AopProxyUtils.ultimateTargetClass(adapter)).isEqualTo(type)
        return adapter
    }

    private fun devContext(vararg properties: String): ApplicationContextRunner =
        contextRunner.withPropertyValues("spring.profiles.active=dev", *properties)

    private companion object {
        const val LEAK_GUIDE = "FirebaseApp은 JVM 전역이다. 남으면 같은 fork에서 뒤에 뜨는 컨텍스트의 배선이 달라진다"
    }
}
