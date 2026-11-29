package com.example.mykku.common.exception

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.common.logging.RequestLogContext
import com.example.mykku.email.EmailAuthController
import com.example.mykku.email.dto.SignupRequest
import com.fasterxml.jackson.core.JsonParseException
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import org.springframework.core.MethodParameter
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.mock.http.MockHttpInputMessage
import org.springframework.validation.BeanPropertyBindingResult
import org.springframework.validation.BindException
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.servlet.resource.NoResourceFoundException

@DisplayName("ExceptionLoggingSupport 단위 테스트")
class ExceptionLoggingSupportTest {

    private val logger = LoggerFactory.getLogger(ExceptionLoggingSupportTest::class.java) as Logger
    private val appender = ListAppender<ILoggingEvent>()

    @BeforeEach
    fun setUp() {
        appender.start()
        logger.addAppender(appender)
        MDC.put(RequestLogContext.REQUEST_ID_KEY, REQUEST_ID)
    }

    @AfterEach
    fun tearDown() {
        logger.detachAppender(appender)
        MDC.clear()
    }

    @Test
    fun `4xx 도메인 예외는 WARN 레벨로 스택트레이스 없이 에러 코드와 함께 기록한다`() {
        val errorCode = AuthErrorCode.INVALID_TOKEN

        ExceptionLoggingSupport.logException(logger, AuthException.invalidToken())

        val event = appender.list.single()
        assertThat(event.level).isEqualTo(Level.WARN)
        assertThat(event.throwableProxy).isNull()
        assertThat(event.formattedMessage)
            .isEqualTo("AuthException[${errorCode.code}]: ${errorCode.message}")
    }

    @Test
    fun `요청 ID는 메시지 접두어가 아니라 로그 패턴이 읽는 MDC로 남는다`() {
        ExceptionLoggingSupport.logException(logger, AuthException.invalidToken())

        val event = appender.list.single()
        assertThat(event.formattedMessage).doesNotContain(REQUEST_ID)
        assertThat(event.mdcPropertyMap).containsEntry(RequestLogContext.REQUEST_ID_KEY, REQUEST_ID)
    }

    @Test
    fun `5xx 도메인 예외는 ERROR 레벨로 스택트레이스와 에러 코드와 함께 기록한다`() {
        val errorCode = AuthErrorCode.OAUTH_SERVER_ERROR

        ExceptionLoggingSupport.logException(logger, AuthException.oauthServerError())

        val event = appender.list.single()
        assertThat(event.level).isEqualTo(Level.ERROR)
        assertThat(event.throwableProxy).isNotNull()
        assertThat(event.formattedMessage)
            .isEqualTo("AuthException[${errorCode.code}]: ${errorCode.message}")
    }

    @Test
    fun `도메인 예외가 아닌 예외는 ERROR 레벨로 스택트레이스와 함께 기록한다`() {
        ExceptionLoggingSupport.logException(logger, IllegalStateException("boom"))

        val event = appender.list.single()
        assertThat(event.level).isEqualTo(Level.ERROR)
        assertThat(event.throwableProxy).isNotNull()
        assertThat(event.formattedMessage).isEqualTo("IllegalStateException: boom")
    }

    @Test
    fun `4xx 상태를 지정한 프레임워크 예외는 WARN 레벨로 스택트레이스 없이 기록한다`() {
        val exception = NoResourceFoundException(HttpMethod.GET, "/.env", ".env")

        ExceptionLoggingSupport.logException(logger, exception, HttpStatus.NOT_FOUND)

        val event = appender.list.single()
        assertThat(event.level).isEqualTo(Level.WARN)
        assertThat(event.throwableProxy).isNull()
        assertThat(event.formattedMessage)
            .isEqualTo("NoResourceFoundException: No static resource .env for request '/.env'.")
    }

    @Test
    fun `5xx 상태를 지정한 예외는 ERROR 레벨로 스택트레이스와 함께 기록한다`() {
        ExceptionLoggingSupport.logException(logger, IllegalStateException("boom"), HttpStatus.INTERNAL_SERVER_ERROR)

        val event = appender.list.single()
        assertThat(event.level).isEqualTo(Level.ERROR)
        assertThat(event.throwableProxy).isNotNull()
    }

    @Test
    fun `요청 본문 검증 실패는 거부된 값·검증 메시지 없이 objectName과 필드·제약 코드만 WARN으로 기록한다`() {
        val exception = MethodArgumentNotValidException(signupParameter(), validatedSignup())

        ExceptionLoggingSupport.logException(logger, exception, HttpStatus.BAD_REQUEST)

        val event = appender.list.single()
        assertThat(event.level).isEqualTo(Level.WARN)
        assertThat(event.throwableProxy).isNull()
        assertThat(event.formattedMessage).isEqualTo(
            "MethodArgumentNotValidException: objectName=signupRequest, errors=[password:Pattern]"
        )
        assertThat(event.formattedMessage).doesNotContain(LEAKED_PASSWORD, LEAKED_EMAIL, PATTERN_MESSAGE)
    }

    @Test
    fun `바인딩 실패의 전역 오류는 objectName과 오류 코드로 필드 오류 뒤에 이어 기록한다`() {
        val bindingResult = validatedSignup().apply { reject("PasswordReused", "이전 비밀번호와 같습니다") }

        ExceptionLoggingSupport.logException(logger, BindException(bindingResult), HttpStatus.BAD_REQUEST)

        assertThat(appender.list.single().formattedMessage).isEqualTo(
            "BindException: objectName=signupRequest, " +
                "errors=[password:Pattern, signupRequest:PasswordReused]"
        )
    }

    @Test
    fun `깨진 JSON은 파서 메시지의 토큰 조각 없이 원인 예외 클래스명만 기록한다`() {
        val cause = assertThrows<JsonParseException> { jacksonObjectMapper().readTree(BROKEN_JSON) }
        val message = "JSON parse error: ${cause.originalMessage}"
        val exception = HttpMessageNotReadableException(message, cause, emptyBody())

        ExceptionLoggingSupport.logException(logger, exception, HttpStatus.BAD_REQUEST)

        val event = appender.list.single()
        assertThat(event.level).isEqualTo(Level.WARN)
        assertThat(event.formattedMessage)
            .isEqualTo("HttpMessageNotReadableException: cause=JsonParseException")
        assertThat(cause.originalMessage).contains(BROKEN_TOKEN)
    }

    @Test
    fun `원인 예외가 없는 본문 읽기 실패는 원인 자리에 하이픈을 기록한다`() {
        val exception = HttpMessageNotReadableException("Required request body is missing: signup", emptyBody())

        ExceptionLoggingSupport.logException(logger, exception, HttpStatus.BAD_REQUEST)

        assertThat(appender.list.single().formattedMessage)
            .isEqualTo("HttpMessageNotReadableException: cause=-")
    }

    private fun validatedSignup(): BeanPropertyBindingResult {
        val request = SignupRequest(email = LEAKED_EMAIL, password = LEAKED_PASSWORD)
        return BeanPropertyBindingResult(request, "signupRequest").also { validator.validate(request, it) }
    }

    private fun signupParameter(): MethodParameter =
        MethodParameter(EmailAuthController::class.java.getMethod("signup", SignupRequest::class.java), 0)

    private fun emptyBody(): MockHttpInputMessage = MockHttpInputMessage(ByteArray(0))

    companion object {
        private const val REQUEST_ID = "abcd1234"
        private const val LEAKED_PASSWORD = "my.pass.word1"
        private const val LEAKED_EMAIL = "leak-check@example.com"
        private const val PATTERN_MESSAGE = "비밀번호는 영문, 숫자, 특수문자를 모두 포함해야 합니다"
        private const val BROKEN_TOKEN = "Secret1234"
        private const val BROKEN_JSON = """{"password":$BROKEN_TOKEN}"""
        private val validator = LocalValidatorFactoryBean().apply { afterPropertiesSet() }
    }
}
