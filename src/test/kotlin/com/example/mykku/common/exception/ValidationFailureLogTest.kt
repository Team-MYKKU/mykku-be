package com.example.mykku.common.exception

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.IThrowableProxy
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.autoconfigure.WebMvcProperties

@DisplayName("검증 실패 로그 - 평문 비밀번호·이메일·검증 메시지 없이 필드·제약 코드만 WARN 한 줄로 남는다 (SEC-03)")
class ValidationFailureLogTest : BaseControllerTest() {

    @Autowired
    private lateinit var webMvcProperties: WebMvcProperties

    @Test
    fun `회원가입 Pattern 위반 - password Pattern만 남고 비밀번호·이메일이 어느 로그에도 없다`() {
        val logs = captureLogs { json().body(signupBody("my.pass.word1")).post(SIGNUP) }

        assertThat(handlerWarning(logs)).contains("objectName=signupRequest, errors=[password:Pattern]")
        assertNoneContains(logs, "my.pass.word1", LEAKED_EMAIL, EMAIL_AUTH_PATTERN)
    }

    @Test
    fun `비밀번호 재설정 Pattern 위반 - newPassword Pattern만 남고 새 비밀번호·이메일·코드가 어느 로그에도 없다`() {
        val body = """{"email":"$LEAKED_EMAIL","code":"$LEAKED_CODE","newPassword":"abcdefgh1"}"""

        val logs = captureLogs { json().body(body).post(RESET) }

        assertThat(handlerWarning(logs)).contains("objectName=resetPasswordRequest, errors=[newPassword:Pattern]")
        assertNoneContains(logs, "abcdefgh1", LEAKED_EMAIL, LEAKED_CODE, EMAIL_AUTH_PATTERN)
    }

    @Test
    fun `비밀번호 변경 Pattern 위반 - newPassword Pattern만 남고 현재·새 비밀번호가 어느 로그에도 없다`() {
        val token = getBearerToken(createAndSaveMember().id)
        val body = """{"currentPassword":"$LEAKED_CURRENT_PASSWORD","newPassword":"zq9"}"""

        val logs = captureLogs { json().header(AUTHORIZATION, token).body(body).put(CHANGE_PASSWORD) }

        assertThat(handlerWarning(logs)).contains("objectName=changePasswordRequest, errors=[newPassword:Pattern]")
        assertNoneContains(logs, "zq9", LEAKED_CURRENT_PASSWORD)
    }

    @Test
    fun `회원가입 다중 위반 - 순서와 관계없이 password Size와 Pattern이 남고 비밀번호가 어느 로그에도 없다`() {
        val logs = captureLogs { json().body(signupBody("zq9")).post(SIGNUP) }

        assertThat(handlerWarning(logs)).contains("password:Size", "password:Pattern")
        assertNoneContains(logs, "zq9", LEAKED_EMAIL)
    }

    @Test
    fun `깨진 JSON - 원인 예외 클래스명만 남고 토큰 조각이 어느 로그에도 없다`() {
        val body = """{"email":"$LEAKED_EMAIL","password":Secret1234}"""

        val logs = captureLogs { json().body(body).post(SIGNUP) }

        assertThat(handlerWarning(logs)).endsWith("HttpMessageNotReadableException: cause=StreamReadException")
        assertNoneContains(logs, "Secret1234", LEAKED_EMAIL)
    }

    @Test
    fun `해결된 예외를 MVC가 따로 WARN으로 남기는 설정은 꺼져 있다`() {
        assertThat(webMvcProperties.isLogResolvedException).isFalse()
    }

    private fun captureLogs(request: () -> Response): List<ILoggingEvent> {
        val root = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as ch.qos.logback.classic.Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        root.addAppender(appender)
        try {
            assertThat(request().statusCode).isEqualTo(400)
        } finally {
            root.detachAppender(appender)
        }
        return synchronized(appender) { appender.list.toList() }
    }

    private fun handlerWarning(logs: List<ILoggingEvent>): String {
        val event = logs.single { it.loggerName == BaseExceptionHandler::class.java.name }
        assertThat(event.level).isEqualTo(Level.WARN)
        assertThat(event.throwableProxy).isNull()
        return event.formattedMessage
    }

    private fun assertNoneContains(logs: List<ILoggingEvent>, vararg sensitive: String) {
        val texts = logs.flatMap { listOf(it.formattedMessage) + throwableMessages(it.throwableProxy) }
        sensitive.forEach { value -> assertThat(texts).noneMatch { it.orEmpty().contains(value) } }
    }

    private fun throwableMessages(proxy: IThrowableProxy?): List<String?> =
        generateSequence(proxy) { it.cause }.map { it.message }.toList()

    private fun json(): RequestSpecification = RestAssured.given().contentType(ContentType.JSON)

    private fun signupBody(password: String): String = """{"email":"$LEAKED_EMAIL","password":"$password"}"""

    private companion object {
        const val SIGNUP = "/api/v1/email-auth/signup"
        const val RESET = "/api/v1/email-auth/reset-password"
        const val CHANGE_PASSWORD = "/api/v1/members/password"
        const val AUTHORIZATION = "Authorization"
        const val LEAKED_EMAIL = "leak-check@example.com"
        const val LEAKED_CODE = "482913"
        const val LEAKED_CURRENT_PASSWORD = "Current!Secret77"
        const val EMAIL_AUTH_PATTERN = "비밀번호는 영문, 숫자, 특수문자를 모두 포함해야 합니다"
    }
}
