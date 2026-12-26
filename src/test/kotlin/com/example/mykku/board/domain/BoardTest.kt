package com.example.mykku.board.domain

import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.board.exception.BoardException
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalDateTime
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@DisplayName("Board 도메인 엔티티 테스트")
class BoardTest {

    @Nested
    @DisplayName("create 메서드")
    inner class Create {

        @Test
        @DisplayName("정상적으로 Board를 생성한다")
        fun `Board 생성 - 정상 케이스`() {
            val board = Board.create(
                title = "테스트 게시판",
                logo = "https://example.com/logo.png",
                displayOrder = 1,
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(board.title).isEqualTo("테스트 게시판")
            assertThat(board.logo).isEqualTo("https://example.com/logo.png")
        }

        @Test
        @DisplayName("생성 시 id는 BoardId(0L)이다")
        fun `Board 생성 - id 초기값`() {
            val board = Board.create(
                title = "테스트 게시판",
                logo = "https://example.com/logo.png",
                displayOrder = 1,
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(board.id).isEqualTo(BoardId(0L))
        }

        @Test
        @DisplayName("생성 시 createdAt과 updatedAt이 설정된다")
        fun `Board 생성 - 시간 설정 검증`() {
            val beforeCreate = LocalDateTime.now()

            val board = Board.create(
                title = "테스트 게시판",
                logo = "https://example.com/logo.png",
                displayOrder = 1,
                visibility = ContentVisibility.PUBLIC
            )

            val afterCreate = LocalDateTime.now()

            assertThat(board.createdAt).isBetween(beforeCreate, afterCreate)
            assertThat(board.updatedAt).isBetween(beforeCreate, afterCreate)
        }

        @Test
        @DisplayName("생성 시 createdAt과 updatedAt이 동일하다")
        fun `Board 생성 - 시간 동일 검증`() {
            val board = Board.create(
                title = "테스트 게시판",
                logo = "https://example.com/logo.png",
                displayOrder = 1,
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(board.createdAt).isEqualTo(board.updatedAt)
        }

        @Test
        @DisplayName("생성할 때 받은 표시 순서를 그대로 갖는다")
        fun `Board 생성 - 표시 순서`() {
            val board = Board.create(
                title = "테스트 게시판", logo = "https://example.com/logo.png", displayOrder = 4,
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(board.displayOrder).isEqualTo(4)
        }
    }

    @Nested
    @DisplayName("reconstitute 메서드")
    inner class Reconstitute {

        @Test
        @DisplayName("저장된 데이터로 Board를 복원한다")
        fun `복원 - 정상 케이스`() {
            val now = LocalDateTime.now()
            val board = Board.reconstitute(
                id = BoardId(1L),
                title = "복원된 게시판",
                logo = "https://example.com/restored-logo.png",
                createdAt = now,
                updatedAt = now,
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(board.id).isEqualTo(BoardId(1L))
            assertThat(board.title).isEqualTo("복원된 게시판")
            assertThat(board.logo).isEqualTo("https://example.com/restored-logo.png")
            assertThat(board.createdAt).isEqualTo(now)
            assertThat(board.updatedAt).isEqualTo(now)
        }

        @Test
        @DisplayName("복원 시 createdAt과 updatedAt이 다를 수 있다")
        fun `복원 - 시간 차이 검증`() {
            val createdAt = LocalDateTime.of(2024, 1, 1, 0, 0, 0)
            val updatedAt = LocalDateTime.of(2024, 6, 15, 12, 30, 0)

            val board = Board.reconstitute(
                id = BoardId(1L),
                title = "복원된 게시판",
                logo = "https://example.com/logo.png",
                createdAt = createdAt,
                updatedAt = updatedAt,
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(board.createdAt).isEqualTo(createdAt)
            assertThat(board.updatedAt).isEqualTo(updatedAt)
            assertThat(board.updatedAt).isAfter(board.createdAt)
        }
    }

    @Nested
    @DisplayName("공개 상태")
    inner class Visibility {

        @ParameterizedTest(name = "{0} 범위 · {1} 게시판 → {2}")
        @CsvSource(
            "GENERAL, PRIVATE, false", "GENERAL, TESTER_ONLY, false", "GENERAL, PUBLIC, true",
            "TESTER, PRIVATE, false", "TESTER, TESTER_ONLY, true", "TESTER, PUBLIC, true",
            "ADMIN, PRIVATE, true", "ADMIN, TESTER_ONLY, true", "ADMIN, PUBLIC, true"
        )
        @DisplayName("보는 범위가 게시판 공개 상태를 볼 수 있을 때만 보인다")
        fun `보는 범위별 노출`(scope: ViewerScope, visibility: ContentVisibility, visible: Boolean) {
            assertThat(boardOf(visibility).isVisibleTo(scope)).isEqualTo(visible)
        }

        @Test
        @DisplayName("보는 범위 밖이면 없는 게시판과 같은 BOARD_NOT_FOUND이고, 범위 안이면 통과한다")
        fun `범위 밖은 없는 게시판`() {
            val exception = assertThrows<BoardException> {
                boardOf(ContentVisibility.TESTER_ONLY).requireVisibleTo(ViewerScope.GENERAL)
            }

            assertThat(exception.errorCode).isEqualTo(BoardErrorCode.BOARD_NOT_FOUND)
            boardOf(ContentVisibility.TESTER_ONLY).requireVisibleTo(ViewerScope.TESTER)
        }

        @Test
        @DisplayName("생성·복원은 받은 공개 상태를 그대로 갖고, 수정은 공개 상태를 바꾸지 않는다")
        fun `생성 복원 수정과 공개 상태`() {
            val created = Board.create("게시판", "logo.png", 1, ContentVisibility.PRIVATE)
            val restored = boardOf(ContentVisibility.TESTER_ONLY)
            restored.update("새 제목", null)

            assertThat(created.visibility).isEqualTo(ContentVisibility.PRIVATE)
            assertThat(restored.visibility).isEqualTo(ContentVisibility.TESTER_ONLY)
        }

        private fun boardOf(visibility: ContentVisibility): Board = Board.reconstitute(
            BoardId(1L), "게시판", "logo.png", AT, AT, visibility = visibility
        )
    }

    private companion object {
        val AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
