package com.example.mykku.config

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.spi.ILoggingEvent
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
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import java.io.FileNotFoundException
import java.nio.file.Path

@DisplayName("FirebaseConfig 배선 테스트")
class FirebaseConfigTest {

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(FirebaseConfig::class.java)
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
    @DisplayName("배포 프로필 dev에서는 빈 키 경로로 FirebaseConfig가 올라온다")
    fun registersFirebaseConfigInDevProfile() {
        contextRunner.withPropertyValues("spring.profiles.active=dev").run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context).hasSingleBean(FirebaseConfig::class.java)
        }
    }

    @ParameterizedTest(name = "{0} 프로필에서는 FirebaseConfig가 올라오지 않는다")
    @ValueSource(strings = ["test", "local"])
    @DisplayName("test·local 프로필에서는 FirebaseConfig가 올라오지 않아 초기화 WARN도 없다")
    fun skipsFirebaseConfigInTestAndLocalProfiles(profile: String) {
        val warnings = warningsDuring {
            contextRunner.withPropertyValues("spring.profiles.active=$profile").run { context ->
                assertThat(context).hasNotFailed()
                assertThat(context).doesNotHaveBean(FirebaseConfig::class.java)
            }
        }

        assertThat(warnings).isEmpty()
    }

    @Test
    @DisplayName("dev 프로필에서 빈 키 경로면 FirebaseApp을 만들지 않고 스택트레이스 없는 WARN 한 줄을 남긴 뒤 기동한다 (OPS-12)")
    fun skipsInitializationForBlankKeyPath() {
        val warnings = warningsDuring {
            devContext().run { context ->
                assertThat(context).hasNotFailed()
                assertThat(FirebaseApp.getApps()).isEmpty()
            }
        }

        assertThat(warnings.map { it.formattedMessage }).containsExactly(BLANK_KEY_PATH_WARNING)
        assertThat(warnings.single().throwableProxy).isNull()
    }

    @Test
    @DisplayName("dev 프로필에서 없는 키 파일 경로면 지금처럼 FileNotFoundException으로 기동이 실패한다")
    fun failsStartupForMissingKeyFile() {
        devContext("firebase.service-account-key-path=${tempDir.resolve("missing.json")}").run { context ->
            assertThat(context).hasFailed()
            assertThat(context.startupFailure).rootCause().isInstanceOf(FileNotFoundException::class.java)
            assertThat(FirebaseApp.getApps()).isEmpty()
        }
    }

    @Test
    @DisplayName("dev 프로필에서 classpath: 키 경로의 파일이 없으면 지금처럼 IllegalStateException으로 기동이 실패한다")
    fun failsStartupForMissingClasspathKey() {
        devContext("firebase.service-account-key-path=classpath:p15-wiring/missing-key.json").run { context ->
            assertThat(context).hasFailed()
            assertThat(context.startupFailure).rootCause()
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessageContaining("classpath:p15-wiring/missing-key.json")
            assertThat(FirebaseApp.getApps()).isEmpty()
        }
    }

    @Test
    @DisplayName("dev 프로필에서 서비스 계정 키 파일이면 기본 FirebaseApp을 만들고 기동한다 (가짜 키, 네트워크 호출 없음)")
    fun initializesDefaultAppForServiceAccountKey() {
        val keyPath = FakeFirebaseCredentials.writeServiceAccountKey(tempDir)

        val warnings = warningsDuring {
            devContext("firebase.service-account-key-path=$keyPath").run { context ->
                assertThat(context).hasNotFailed()
                assertThat(FirebaseApp.getApps().map { it.name }).containsExactly(FirebaseApp.DEFAULT_APP_NAME)
            }
        }

        assertThat(warnings).isEmpty()
    }

    @Test
    @DisplayName("FirebaseApp이 이미 있으면 키 경로를 읽지 않고 그 앱을 그대로 둔 채 기동한다")
    fun keepsExistingAppWithoutReadingKeyPath() {
        val existing = FakeFirebaseCredentials.initializeDefaultApp(tempDir)

        devContext("firebase.service-account-key-path=${tempDir.resolve("missing.json")}").run { context ->
            assertThat(context).hasNotFailed()
            assertThat(FirebaseApp.getApps()).containsExactly(existing)
        }
    }

    @Test
    @DisplayName("FirebaseApp이 이미 있으면 빈 키 경로여도 WARN 없이 그 앱을 그대로 둔 채 기동한다")
    fun keepsExistingAppWithoutWarningForBlankKeyPath() {
        val existing = FakeFirebaseCredentials.initializeDefaultApp(tempDir)

        val warnings = warningsDuring {
            devContext().run { context ->
                assertThat(context).hasNotFailed()
                assertThat(FirebaseApp.getApps()).containsExactly(existing)
            }
        }

        assertThat(warnings).isEmpty()
    }

    private fun warningsDuring(block: () -> Unit): List<ILoggingEvent> =
        LogCapture(FirebaseConfig::class.java).use { logs ->
            block()
            logs.events(Level.WARN)
        }

    private fun devContext(vararg properties: String): ApplicationContextRunner =
        contextRunner.withPropertyValues("spring.profiles.active=dev", *properties)

    private companion object {
        const val LEAK_GUIDE = "FirebaseApp은 JVM 전역이다. 남으면 같은 fork에서 뒤에 뜨는 컨텍스트의 배선이 달라진다"
        const val BLANK_KEY_PATH_WARNING =
            "firebase.service-account-key-path가 비어 있어 FCM 초기화를 건너뜁니다. FCM 푸시는 발송되지 않습니다"
    }
}
