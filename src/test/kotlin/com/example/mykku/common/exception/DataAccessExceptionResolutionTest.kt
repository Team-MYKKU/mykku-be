package com.example.mykku.common.exception

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.redisson.client.RedisException
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.dao.ConcurrencyFailureException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.InvalidDataAccessApiUsageException
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.dao.QueryTimeoutException
import org.springframework.dao.TransientDataAccessResourceException
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.orm.jpa.JpaOptimisticLockingFailureException
import org.springframework.web.servlet.HandlerExceptionResolver
import jakarta.persistence.OptimisticLockException
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("데이터 접근·Redis 예외의 응답 바이트와 핸들러 로그 레벨 현재 동작 (BUG-34 핸들러 전후 고정)")
class DataAccessExceptionResolutionTest : BaseControllerTest() {

    @Autowired
    @Qualifier("handlerExceptionResolver")
    private lateinit var exceptionResolver: HandlerExceptionResolver

    @ParameterizedTest(name = "{displayName} [{0}]")
    @MethodSource("optimisticLockingFailures")
    @DisplayName("현재 동작 - 낙관적 잠금 실패 예외 세 종류(Object·Jpa·기본 OptimisticLocking)는 500 C402 응답 바이트다")
    fun `현재 동작 - 낙관적 잠금 실패 예외는 500 C402 응답 바이트다`(exception: Exception) {
        val response = resolve(exception)

        assertExact(response, CommonErrorCode.INTERNAL_SERVER_ERROR)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @MethodSource("otherFailures")
    @DisplayName("현재 동작 - 낙관적 잠금이 아닌 동시성·데이터 접근·Redis 예외는 지금 핸들러의 응답 바이트와 로그 레벨 한 줄이다")
    fun `현재 동작 - 낙관적 잠금이 아닌 예외의 응답 바이트와 로그 레벨`(
        exception: Exception,
        errorCode: CommonErrorCode,
        level: Level
    ) {
        val (response, events) = LogCapture(BaseExceptionHandler::class.java).use { logs ->
            resolve(exception) to listOf(Level.ERROR, Level.WARN, Level.INFO).flatMap { logs.events(it) }
        }

        assertExact(response, errorCode)
        assertThat(events.map { it.level }).containsExactly(level)
        assertThat(events.single().formattedMessage).startsWith("${exception::class.simpleName}: ")
    }

    private fun resolve(exception: Exception): MockHttpServletResponse {
        val response = MockHttpServletResponse()
        val request = MockHttpServletRequest("GET", "/api/v1/contract-probe")
        assertThat(exceptionResolver.resolveException(request, response, null, exception)).isNotNull()
        return response
    }

    private fun assertExact(response: MockHttpServletResponse, errorCode: CommonErrorCode) {
        assertThat(response.status).isEqualTo(errorCode.status.value())
        assertThat(response.contentType).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.contentAsByteArray, UTF_8)).isEqualTo(ErrorResponseBytes.of(errorCode))
    }

    companion object {
        private const val PROBE = "contract-probe"

        @JvmStatic
        fun optimisticLockingFailures(): List<Exception> = listOf(
            ObjectOptimisticLockingFailureException(FeedCommentJpaEntity::class.java, 1L),
            JpaOptimisticLockingFailureException(OptimisticLockException(PROBE)),
            OptimisticLockingFailureException(PROBE)
        )

        @JvmStatic
        fun otherFailures(): List<Arguments> = listOf(
            Arguments.of(PessimisticLockingFailureException(PROBE), CommonErrorCode.RESOURCE_LOCK_CONFLICT, Level.WARN),
            Arguments.of(QueryTimeoutException(PROBE), CommonErrorCode.RESOURCE_LOCK_CONFLICT, Level.WARN),
            Arguments.of(DataIntegrityViolationException(PROBE), CommonErrorCode.DATA_INTEGRITY_VIOLATION, Level.WARN),
            Arguments.of(RedisException(PROBE), CommonErrorCode.REDIS_CONNECTION_FAILURE, Level.ERROR),
            serverError(ConcurrencyFailureException(PROBE)),
            serverError(TransientDataAccessResourceException(PROBE)),
            serverError(InvalidDataAccessApiUsageException(PROBE))
        )

        private fun serverError(exception: Exception): Arguments =
            Arguments.of(exception, CommonErrorCode.INTERNAL_SERVER_ERROR, Level.ERROR)
    }
}
