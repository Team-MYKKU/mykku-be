package com.example.mykku.common.exception

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LogCapture
import jakarta.persistence.OptimisticLockException
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.StaleObjectStateException
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.orm.jpa.JpaOptimisticLockingFailureException
import org.springframework.web.servlet.HandlerExceptionResolver
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("낙관적 잠금 실패 전용 핸들러 - 응답과 로그 레벨·스택은 지금과 같고(500 C402, ERROR+스택) 로그 문구와 원인 예외 이름으로만 구분한다 (BUG-34)")
class OptimisticLockingFailureLogTest : BaseControllerTest() {

    @Autowired
    @Qualifier("handlerExceptionResolver")
    private lateinit var exceptionResolver: HandlerExceptionResolver

    @ParameterizedTest(name = "{displayName} [{0}]")
    @MethodSource("optimisticLockingFailures")
    @DisplayName("낙관적 잠금 실패 예외는 500 C402 응답 바이트이고, 동시 변경 충돌 문구와 원인 예외 이름을 앞에 둔 ERROR 한 줄을 스택과 함께 남긴다")
    fun `낙관적 잠금 실패는 500 C402 응답에 문구로 구분한 ERROR를 스택과 함께 남긴다`(exception: Exception, cause: String) {
        val (response, logs) = LogCapture(BaseExceptionHandler::class.java).use { capture ->
            resolve(exception) to listOf(Level.ERROR, Level.WARN, Level.INFO).flatMap { capture.events(it) }
        }

        assertThat(response.status).isEqualTo(500)
        assertThat(response.contentType).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.contentAsByteArray, UTF_8))
            .isEqualTo(ErrorResponseBytes.of(CommonErrorCode.INTERNAL_SERVER_ERROR))
        assertThat(logs.map { it.level }).containsExactly(Level.ERROR)
        assertThat(logs.single().formattedMessage)
            .isEqualTo("동시 변경 충돌(낙관적 잠금 실패) cause=$cause - ${exception::class.simpleName}: ${exception.message}")
        assertThat(logs.single().throwableProxy.className).isEqualTo(exception::class.java.name)
    }

    private fun resolve(exception: Exception): MockHttpServletResponse {
        val response = MockHttpServletResponse()
        val request = MockHttpServletRequest("GET", "/api/v1/contract-probe")
        assertThat(exceptionResolver.resolveException(request, response, null, exception)).isNotNull()
        return response
    }

    companion object {
        private const val PROBE = "contract-probe"
        private const val NO_CAUSE = "-"
        private val ENTITY_CLASS: Class<FeedCommentJpaEntity> = FeedCommentJpaEntity::class.java
        private val ENTITY_NAME: String = ENTITY_CLASS.name

        @JvmStatic
        fun optimisticLockingFailures(): List<Arguments> = listOf(
            Arguments.of(staleRowFailure(), StaleObjectStateException::class.simpleName),
            Arguments.of(ObjectOptimisticLockingFailureException(ENTITY_CLASS, 1L), NO_CAUSE),
            Arguments.of(
                JpaOptimisticLockingFailureException(OptimisticLockException(PROBE)),
                OptimisticLockException::class.simpleName
            ),
            Arguments.of(OptimisticLockingFailureException(PROBE), NO_CAUSE)
        )

        private fun staleRowFailure(): ObjectOptimisticLockingFailureException =
            ObjectOptimisticLockingFailureException(ENTITY_CLASS, 1L, PROBE, StaleObjectStateException(ENTITY_NAME, 1L))
    }
}
