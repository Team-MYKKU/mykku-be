package com.example.mykku.admin.config

import ch.qos.logback.classic.Level
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.mock.web.MockHttpServletRequest

@DisplayName("관리자 토큰 확인 - 입력이나 설정이 공백이면 비교 없이 실패, 설정이 비거나 짧으면 기동 때 ERROR 로그만 (SEC-24)")
class AdminInterceptorTokenTest {

    @ParameterizedTest(name = "설정 [{0}] 입력 [{1}]")
    @CsvSource(
        "'', ''",
        "'', x",
        "' ', ' '",
        "' ', ''",
        "' ', x",
        "'   ', '   '",
        "$STRONG, ''",
        "$STRONG, ' '"
    )
    @DisplayName("설정이나 입력이 공백이면 false이고 세션을 만들지 않는다")
    fun `공백 토큰은 실패하고 세션이 없다`(configured: String, input: String) {
        val request = MockHttpServletRequest()

        assertThat(AdminInterceptor(configured, AdminSecurityProperties()).authenticate(input, request)).isFalse()
        assertThat(request.getSession(false)).isNull()
    }

    @Test
    @DisplayName("설정과 같은 토큰이면 true이고 인증 세션을 만든다, 다르면 false이고 세션이 없다")
    fun `정상 설정은 지금처럼 비교한다`() {
        val success = MockHttpServletRequest()
        val failure = MockHttpServletRequest()

        assertThat(AdminInterceptor(STRONG, AdminSecurityProperties()).authenticate(STRONG, success)).isTrue()
        assertThat(success.getSession(false)?.getAttribute(SESSION_KEY)).isEqualTo(true)
        assertThat(AdminInterceptor(STRONG, AdminSecurityProperties()).authenticate("$STRONG ", failure)).isFalse()
        assertThat(failure.getSession(false)).isNull()
    }

    @ParameterizedTest(name = "설정 [{0}]")
    @CsvSource("''", "' '")
    @DisplayName("설정이 공백이면 기동 때 값 없이 ERROR 한 줄을 남기고 빈은 만들어진다")
    fun `공백 설정은 ERROR 로그`(configured: String) {
        val errors = errorsWhileCreating(configured)

        assertThat(errors).containsExactly(AdminInterceptor.BLANK_TOKEN_LOG)
    }

    @Test
    @DisplayName("설정이 32자보다 짧으면 길이와 기준만 ERROR로 남기고 토큰 값은 남기지 않는다")
    fun `짧은 설정은 길이만 ERROR 로그`() {
        val errors = errorsWhileCreating(SHORT)

        assertThat(errors).singleElement().asString()
            .contains("length=${SHORT.length}", "minimum=${AdminInterceptor.MIN_TOKEN_LENGTH}")
            .doesNotContain(SHORT)
    }

    @Test
    @DisplayName("설정이 32자 이상이면 기동 로그가 없다")
    fun `충분한 설정은 로그가 없다`() {
        assertThat(errorsWhileCreating(STRONG)).isEmpty()
    }

    private fun errorsWhileCreating(configured: String): List<String> {
        return LogCapture(AdminInterceptor::class.java).use { capture ->
            AdminInterceptor(configured, AdminSecurityProperties())
            capture.messages(Level.ERROR) + capture.messages(Level.WARN)
        }
    }

    private companion object {
        const val SESSION_KEY = "ADMIN_AUTHENTICATED"
        const val SHORT = "short-admin-token"
        const val STRONG = "0123456789abcdef0123456789abcdef"
    }
}
