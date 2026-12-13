package com.example.mykku.board.domain

import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.domain.vo.BoardOrder
import com.example.mykku.board.exception.BoardOrderMismatchException
import com.example.mykku.common.exception.CommonErrorCode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("BoardOrder 값 객체 테스트")
class BoardOrderTest {

    @Test
    @DisplayName("지금 있는 게시판 ID를 빠짐없이 한 번씩 보내면 보낸 순서대로 1부터 위치를 매긴다")
    fun `보낸 순서대로 1부터 위치를 매긴다`() {
        val order = BoardOrder.of(listOf(3L, 1L, 2L), setOf(1L, 2L, 3L))

        assertThat(listOf(3L, 1L, 2L).map { order.positionOf(BoardId(it)) }).containsExactly(1, 2, 3)
    }

    @Test
    @DisplayName("게시판이 하나도 없으면 빈 목록을 받는다")
    fun `게시판이 없으면 빈 목록을 받는다`() {
        BoardOrder.of(emptyList(), emptySet())
    }

    @Test
    @DisplayName("지금 있는 게시판 ID가 빠지면 C101 예외에 빠진 ID를 담는다")
    fun `빠진 ID가 있으면 실패한다`() {
        val exception = assertThrows<BoardOrderMismatchException> { BoardOrder.of(listOf(3L, 1L), setOf(1L, 2L, 3L)) }

        assertThat(exception.errorCode).isEqualTo(CommonErrorCode.INVALID_INPUT)
        assertThat(exception.missingBoardIds).containsExactly(2L)
        assertThat(exception.duplicatedBoardIds).isEmpty()
        assertThat(exception.unknownBoardIds).isEmpty()
    }

    @Test
    @DisplayName("같은 ID를 두 번 보내면 개수가 맞아도 C101 예외에 중복 ID를 담는다")
    fun `중복 ID가 있으면 실패한다`() {
        val exception = assertThrows<BoardOrderMismatchException> {
            BoardOrder.of(listOf(1L, 2L, 2L, 3L), setOf(1L, 2L, 3L))
        }

        assertThat(exception.errorCode).isEqualTo(CommonErrorCode.INVALID_INPUT)
        assertThat(exception.duplicatedBoardIds).containsExactly(2L)
        assertThat(exception.missingBoardIds).isEmpty()
    }

    @Test
    @DisplayName("없는 게시판 ID를 섞으면 C101 예외에 없는 ID를 담는다")
    fun `없는 ID가 있으면 실패한다`() {
        val exception = assertThrows<BoardOrderMismatchException> {
            BoardOrder.of(listOf(1L, 9L, 2L, 3L), setOf(1L, 2L, 3L))
        }

        assertThat(exception.errorCode).isEqualTo(CommonErrorCode.INVALID_INPUT)
        assertThat(exception.unknownBoardIds).containsExactly(9L)
        assertThat(exception.missingBoardIds).isEmpty()
    }
}
