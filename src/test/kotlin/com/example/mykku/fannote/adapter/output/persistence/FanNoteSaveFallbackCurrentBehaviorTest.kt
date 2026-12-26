package com.example.mykku.fannote.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.exception.BaseExceptionHandler
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.ErrorResponse
import com.example.mykku.fannote.application.port.output.FanNoteRepository
import com.example.mykku.fannote.domain.entity.FanNote
import com.example.mykku.fannote.domain.vo.FanNoteId
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowable
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.http.ResponseEntity
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver
import java.time.LocalDate

@DisplayName("덕질노트 어댑터 save의 도달 불가 분기 현재 동작 (P35-③ MAINT-36 기준)")
class FanNoteSaveFallbackCurrentBehaviorTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var fanNoteRepository: FanNoteRepository

    @Test
    @DisplayName("행이 없는 id로 덕질노트를 save하면 전역 핸들러에서 500 C402가 되는 예외이고 행이 생기지 않는다")
    fun `행 없는 덕질노트 수정`() {
        val before = fanNoteRepository.findAll(PAGE, ViewerScope.ADMIN).totalElements

        val thrown = catchThrowable {
            fanNoteRepository.save(missingFanNote())
            flushAndClear()
        }

        assertMapsToInternalServerError(thrown)
        assertThat(fanNoteRepository.findById(FanNoteId.of(MISSING_ID))).isNull()
        assertThat(fanNoteRepository.findAll(PAGE, ViewerScope.ADMIN).totalElements).isEqualTo(before)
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

    private fun missingFanNote(): FanNote =
        FanNote.reconstitute(
            id = FanNoteId.of(MISSING_ID),
            title = "없는 덕질노트",
            subtitle = null,
            content = null,
            productionDate = LocalDate.of(2026, 2, 2),
            coverImageUrl = null,
            visibility = ContentVisibility.PUBLIC
        )

    private companion object {
        const val MISSING_ID = 987_654L
        val PAGE: Pageable = PageRequest.of(0, 1)
    }
}
