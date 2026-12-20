package com.example.mykku.event.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.exception.BaseExceptionHandler
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.ErrorResponse
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowable
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.ResponseEntity
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver
import java.time.LocalDateTime

@DisplayName("이벤트 어댑터 save의 도달 불가 분기 현재 동작 (P37-② MAINT-78 기준)")
class EventSaveFallbackCurrentBehaviorTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var eventRepository: EventRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Test
    @DisplayName("행이 없는 id로 이벤트를 save하면 전역 핸들러에서 500 C402가 되는 예외이고 행이 생기지 않는다")
    fun `행 없는 이벤트 수정`() {
        val before = eventJpaRepository.count()

        val thrown = catchThrowable {
            eventRepository.save(missingEvent())
            flushAndClear()
        }

        assertMapsToInternalServerError(thrown)
        assertThat(eventJpaRepository.existsById(MISSING_ID)).isFalse()
        assertThat(eventJpaRepository.count()).isEqualTo(before)
    }

    private fun assertMapsToInternalServerError(thrown: Throwable?) {
        assertThat(thrown).isInstanceOf(Exception::class.java)
        val exception = thrown as Exception
        val handler = BaseExceptionHandler()
        val method = ExceptionHandlerMethodResolver(BaseExceptionHandler::class.java).resolveMethod(exception)!!
        val response = method.invoke(handler, exception) as ResponseEntity<*>

        assertThat(response.statusCode.value()).isEqualTo(CommonErrorCode.INTERNAL_SERVER_ERROR.status.value())
        assertThat((response.body as ErrorResponse).code).isEqualTo(CommonErrorCode.INTERNAL_SERVER_ERROR.code)
    }

    private fun missingEvent(): Event =
        Event.reconstitute(
            id = EventId.of(MISSING_ID),
            title = "없는 이벤트",
            subTitle = null,
            description = null,
            startedAt = STAMP,
            expiredAt = STAMP.plusDays(7),
            thumbnailUrl = "https://cdn.example.com/thumb.png",
            type = EventType.GENERAL,
            googleFormUrl = null,
            status = EventStatusType.ACTIVE,
            createdAt = STAMP,
            updatedAt = STAMP,
            visibility = ContentVisibility.PUBLIC
        )

    private companion object {
        const val MISSING_ID = 987_654L
        val STAMP: LocalDateTime = LocalDateTime.of(2026, 2, 2, 10, 0)
    }
}
