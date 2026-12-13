package com.example.mykku.common.logging

import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.joran.JoranConfigurator
import ch.qos.logback.core.AsyncAppenderBase
import ch.qos.logback.core.rolling.RollingFileAppender
import ch.qos.logback.core.rolling.TimeBasedRollingPolicy
import ch.qos.logback.core.status.Status
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.slf4j.Logger
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate

/**
 * logback-spring.xml의 dev·prod 블록을 그대로 꺼내 로그 경로만 임시 디렉터리로 바꿔 읽는다.
 * CI 테스트는 test 프로파일이라 dev 블록을 거치지 않으므로, 설정 오류와 보관 총량 상한을 여기서 확인한다.
 */
@DisplayName("dev·prod 로그 파일 보관 - 패턴은 그대로, 보관 파일 총량 상한 3GB (OPS-21)")
class LogbackFileRetentionTest {

    @TempDir
    lateinit var logDir: Path

    @ParameterizedTest
    @ValueSource(strings = ["dev", "prod"])
    fun `프로파일 블록은 설정 오류 없이 읽히고 파일 이름 패턴과 보관 일수는 그대로다`(profile: String) {
        val context = configure(profileConfig(profile))
        try {
            val policy = fileAppender(context).rollingPolicy as TimeBasedRollingPolicy<*>

            assertThat(context.statusManager.copyOfStatusList).noneMatch { it.level == Status.ERROR }
            assertThat(policy.fileNamePattern).isEqualTo("$logDir/mykku.%d{yyyy-MM-dd}.log")
            assertThat(policy.maxHistory).isEqualTo(MAX_HISTORY)
        } finally {
            context.stop()
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["dev", "prod"])
    fun `보관 파일 총량이 상한을 넘으면 오래된 보관 파일부터 지운다`(profile: String) {
        assertThat(profileConfig(profile)).contains(TOTAL_SIZE_CAP)
        val context = configure(profileConfig(profile).replace(TOTAL_SIZE_CAP, SMALL_CAP))
        try {
            val archives = (1..ARCHIVE_COUNT).map { archive(LocalDate.now().minusDays(it.toLong())) }
            val policy = fileAppender(context).rollingPolicy as TimeBasedRollingPolicy<*>

            // 롤오버 때 logback이 부르는 정리 작업. 보관 일수 정리 뒤 총량 상한을 적용한다
            policy.timeBasedFileNamingAndTriggeringPolicy.archiveRemover.cleanAsynchronously(Instant.now()).get()

            assertThat(archives.filter(Files::exists)).containsExactlyElementsOf(archives.take(KEPT_ARCHIVES))
        } finally {
            context.stop()
        }
    }

    private fun profileConfig(profile: String): String {
        val xml = requireNotNull(javaClass.getResource("/logback-spring.xml")).readText()
        val head = xml.substringBefore("<springProfile")
        val block = xml.substringAfter("<springProfile name=\"$profile\">").substringBefore("</springProfile>")
        return (head + block + "</configuration>").replace("value=\"/app/logs\"", "value=\"$logDir\"")
    }

    private fun configure(xml: String): LoggerContext = LoggerContext().apply {
        JoranConfigurator().also { it.context = this }.doConfigure(xml.byteInputStream())
    }

    private fun fileAppender(context: LoggerContext): RollingFileAppender<*> {
        val async = context.getLogger(Logger.ROOT_LOGGER_NAME).getAppender("ASYNC_FILE") as AsyncAppenderBase<*>
        return async.getAppender("FILE") as RollingFileAppender<*>
    }

    private fun archive(date: LocalDate): Path =
        Files.write(logDir.resolve("mykku.$date.log"), ByteArray(ARCHIVE_BYTES))

    private companion object {
        const val MAX_HISTORY = 30
        const val TOTAL_SIZE_CAP = "<totalSizeCap>3GB</totalSizeCap>"
        const val SMALL_CAP = "<totalSizeCap>3KB</totalSizeCap>"
        const val ARCHIVE_COUNT = 5
        const val ARCHIVE_BYTES = 1024
        const val KEPT_ARCHIVES = 3
    }
}
