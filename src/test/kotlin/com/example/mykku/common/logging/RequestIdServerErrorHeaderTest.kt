package com.example.mykku.common.logging

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contract.header.HeaderSummary
import com.example.mykku.email.tool.RedisVerificationCodeManager
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Named
import org.junit.jupiter.api.Named.named
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.RETURNS_DEFAULTS
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.stubbing.Answer
import org.redisson.api.RBucket
import org.redisson.api.RedissonClient
import org.redisson.client.RedisConnectionException
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.util.AopTestUtils
import org.springframework.test.util.ReflectionTestUtils
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("5xx 응답의 X-Request-ID 고정 - Redis 장애로 500 C401이 나도 요청 ID 규칙·헤더 목록·본문 바이트가 같다")
class RequestIdServerErrorHeaderTest : BaseControllerTest() {

    @Autowired
    private lateinit var redisVerificationCodeManager: RedisVerificationCodeManager

    private var originalClient: RedissonClient? = null

    @BeforeEach
    fun injectRedisFailure() {
        originalClient = ReflectionTestUtils.getField(codeManager(), CLIENT_FIELD) as RedissonClient
        ReflectionTestUtils.setField(codeManager(), CLIENT_FIELD, failingClient())
    }

    @AfterEach
    fun restoreRedisClient() {
        originalClient?.let { ReflectionTestUtils.setField(codeManager(), CLIENT_FIELD, it) }
    }

    @ParameterizedTest(name = "X-Request-ID 요청 {0}")
    @MethodSource("requestIds")
    fun `코드 발송 중 Redis 장애 - 500 C401 본문 바이트와 X-Request-ID 규칙이 같다`(sent: String?) {
        val response = sendCode(sent)

        assertThat(response.statusCode).isEqualTo(500)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(REDIS_FAILURE_BODY)
        assertThat(HeaderSummary.of(response, sent)).isEqualTo(summaryLine(sent))
        sent?.let { assertThat(response.header(REQUEST_ID_HEADER)).isEqualTo(it) }
    }

    private fun sendCode(requestId: String?): Response {
        val spec = RestAssured.given()
            .contentType(ContentType.JSON)
            .body("""{"email":"request-id-5xx@example.com","purpose":"SIGNUP"}""")
        requestId?.let { spec.header(REQUEST_ID_HEADER, it) }
        return spec.post("/api/v1/email-auth/send-code")
    }

    private fun summaryLine(sent: String?): String {
        val rule = if (sent == null) "생성값(^[0-9a-f]{8}$)" else "보낸 값 그대로"
        return "HTTP 500 | 헤더 [Content-Type, X-Request-ID] | Content-Type application/json | X-Request-ID $rule"
    }

    private fun codeManager(): RedisVerificationCodeManager =
        AopTestUtils.getUltimateTargetObject(redisVerificationCodeManager)

    private fun failingClient(): RedissonClient {
        val bucket = mock(RBucket::class.java, FAILURE)
        val client = mock(RedissonClient::class.java, FAILURE)
        doReturn(bucket).`when`(client).getBucket<String>(anyString())
        return client
    }

    companion object {
        private const val CLIENT_FIELD = "redissonClient"
        private const val REQUEST_ID_HEADER = "X-Request-ID"
        private const val INJECTED_FAILURE = "테스트가 주입한 Redis 연결 실패"
        private val REDIS_FAILURE_BODY = CommonErrorCode.REDIS_CONNECTION_FAILURE.let {
            """{"code":"${it.code}","message":"${it.message}"}"""
        }
        private val FAILURE = Answer<Any?> { invocation ->
            if (invocation.method.declaringClass == Any::class.java) {
                return@Answer RETURNS_DEFAULTS.answer(invocation)
            }
            throw RedisConnectionException(INJECTED_FAILURE)
        }

        @JvmStatic
        fun requestIds(): List<Named<String?>> = listOf(
            named("없음", null),
            named("abc-123", "abc-123"),
            named("ASCII 100자", "r".repeat(100)),
            named("빈 값", ""),
            named("공백 포함 'abc def'", "abc def"),
            named("공백·슬래시 포함 'a b/c'", "a b/c"),
            named("허용 문자 65자", "req-" + "9".repeat(61)),
            named("UUID", "3f2504e0-4f89-41d3-9a0c-0305e82c3301")
        )
    }
}
