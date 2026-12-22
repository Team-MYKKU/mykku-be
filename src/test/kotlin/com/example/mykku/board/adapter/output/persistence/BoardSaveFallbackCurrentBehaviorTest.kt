package com.example.mykku.board.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.exception.BaseExceptionHandler
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.ErrorResponse
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowable
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.ResponseEntity
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver
import java.time.LocalDateTime

@DisplayName("게시판 어댑터 save의 도달 불가 분기 현재 동작 (P37-② MAINT-78 기준)")
class BoardSaveFallbackCurrentBehaviorTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var boardRepository: BoardRepository

    @Test
    @DisplayName("행이 없는 id로 게시판를 save하면 전역 핸들러에서 500 C402가 되는 예외이고 행이 생기지 않는다")
    fun `행 없는 게시판 수정`() {
        val before = boardJpaRepository.count()

        val thrown = catchThrowable {
            boardRepository.save(missingBoard())
            flushAndClear()
        }

        assertMapsToInternalServerError(thrown)
        assertThat(boardJpaRepository.existsById(MISSING_ID)).isFalse()
        assertThat(boardJpaRepository.count()).isEqualTo(before)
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

    private fun missingBoard(): Board =
        Board.reconstitute(
            BoardId.of(MISSING_ID), "없는 게시판", "https://cdn.example.com/logo.png", STAMP, STAMP,
            visibility = ContentVisibility.PUBLIC
        )

    private companion object {
        const val MISSING_ID = 987_654L
        val STAMP: LocalDateTime = LocalDateTime.of(2026, 2, 2, 10, 0)
    }
}
