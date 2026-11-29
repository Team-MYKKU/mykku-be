package com.example.mykku.common.exception

import com.example.mykku.BaseControllerTest
import io.restassured.path.json.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.redisson.client.RedisConnectionException
import org.redisson.client.RedisException
import org.redisson.client.RedisTimeoutException
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.dao.CannotAcquireLockException
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.dao.QueryTimeoutException
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.servlet.HandlerExceptionResolver
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("락 충돌·Redis·예상하지 못한 예외의 공통 에러 매핑 테스트 (C301, C401, C402)")
class CommonServerErrorMappingTest : BaseControllerTest() {

    @Autowired
    @Qualifier("handlerExceptionResolver")
    private lateinit var exceptionResolver: HandlerExceptionResolver

    @ParameterizedTest(name = "{0} → {2} {1}")
    @MethodSource("exceptions")
    fun `앱 예외 처리기는 예외 타입별 지금 상태(409·500)와 CommonErrorCode의 code·고정 message로 응답하고 예외 메시지는 본문에 넣지 않는다`(
        exception: Exception,
        errorCode: CommonErrorCode,
        expectedStatus: Int
    ) {
        val response = MockHttpServletResponse()
        exceptionResolver.resolveException(MockHttpServletRequest("GET", "/api/error-codes"), response, null, exception)

        val body = String(response.contentAsByteArray, UTF_8)
        assertThat(response.status).isEqualTo(expectedStatus)
        assertThat(JsonPath.from(body).getString("code")).isEqualTo(errorCode.code)
        assertThat(JsonPath.from(body).getString("message")).isEqualTo(errorCode.message)
        assertThat(body).doesNotContain(DETAIL)
    }

    companion object {
        private const val DETAIL = "internal-detail-probe"

        @JvmStatic
        fun exceptions(): List<Arguments> = listOf(
            Arguments.of(PessimisticLockingFailureException(DETAIL), CommonErrorCode.RESOURCE_LOCK_CONFLICT, 409),
            Arguments.of(CannotAcquireLockException(DETAIL), CommonErrorCode.RESOURCE_LOCK_CONFLICT, 409),
            Arguments.of(QueryTimeoutException(DETAIL), CommonErrorCode.RESOURCE_LOCK_CONFLICT, 409),
            Arguments.of(RedisException(DETAIL), CommonErrorCode.REDIS_CONNECTION_FAILURE, 500),
            Arguments.of(RedisConnectionException(DETAIL), CommonErrorCode.REDIS_CONNECTION_FAILURE, 500),
            Arguments.of(RedisTimeoutException(DETAIL), CommonErrorCode.REDIS_CONNECTION_FAILURE, 500),
            Arguments.of(RuntimeException(DETAIL), CommonErrorCode.INTERNAL_SERVER_ERROR, 500)
        )
    }
}
