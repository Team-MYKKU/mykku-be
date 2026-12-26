package com.example.mykku.board.application.usecase

import com.example.mykku.board.application.dto.DeleteBoardCommand
import com.example.mykku.board.application.port.output.BoardFeedPort
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardFeedAction
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.board.exception.BoardException
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.image.ImageCleanupPort
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("게시판 삭제 유스케이스 단위 테스트 (ARCH-07)")
class DeleteBoardUseCaseImplTest {

    @Mock
    private lateinit var boardRepository: BoardRepository

    @Mock
    private lateinit var boardFeedPort: BoardFeedPort

    @Mock
    private lateinit var imageCleanupPort: ImageCleanupPort

    @InjectMocks
    private lateinit var useCase: DeleteBoardUseCaseImpl

    @Test
    @DisplayName("글이 없으면 처리 방식과 대상을 보지 않고 글 수 → 게시판 조회 → 삭제 → 로고 정리 순서다")
    fun `글 없는 게시판`() {
        whenever(boardFeedPort.countByBoardId(BOARD_ID)).thenReturn(0)
        whenever(boardRepository.findById(BoardId.of(BOARD_ID))).thenReturn(board(BOARD_ID))

        useCase.execute(DeleteBoardCommand(BOARD_ID, BoardFeedAction.MOVE, MISSING_ID))

        inOrder(boardFeedPort, boardRepository, imageCleanupPort) {
            verify(boardFeedPort).countByBoardId(BOARD_ID)
            verify(boardRepository, times(2)).findById(BoardId.of(BOARD_ID))
            verify(boardRepository).delete(any())
            verify(imageCleanupPort).deleteAfterCommit(listOf(LOGO))
        }
        verify(boardRepository, never()).existsById(any())
        verify(boardFeedPort, never()).moveFeeds(any(), any())
        verify(boardFeedPort, never()).deleteFeeds(any())
    }

    @Test
    @DisplayName("MOVE는 대상을 확인하고 글을 옮긴 뒤 게시판을 다시 읽어 지운다")
    fun `MOVE`() {
        whenever(boardFeedPort.countByBoardId(BOARD_ID)).thenReturn(2)
        whenever(boardRepository.findById(BoardId.of(BOARD_ID))).thenReturn(board(BOARD_ID))
        whenever(boardRepository.existsById(BoardId.of(TARGET_ID))).thenReturn(true)

        useCase.execute(DeleteBoardCommand(BOARD_ID, BoardFeedAction.MOVE, TARGET_ID))

        inOrder(boardFeedPort, boardRepository) {
            verify(boardFeedPort).countByBoardId(BOARD_ID)
            verify(boardRepository).findById(BoardId.of(BOARD_ID))
            verify(boardRepository).existsById(BoardId.of(TARGET_ID))
            verify(boardFeedPort).moveFeeds(BOARD_ID, TARGET_ID)
            verify(boardRepository).findById(BoardId.of(BOARD_ID))
            verify(boardRepository).delete(any())
        }
    }

    @Test
    @DisplayName("DELETE는 대상을 보지 않고 글을 지운 뒤 게시판을 지운다")
    fun `DELETE`() {
        whenever(boardFeedPort.countByBoardId(BOARD_ID)).thenReturn(1)
        whenever(boardRepository.findById(BoardId.of(BOARD_ID))).thenReturn(board(BOARD_ID))

        useCase.execute(DeleteBoardCommand(BOARD_ID, BoardFeedAction.DELETE, TARGET_ID))

        inOrder(boardFeedPort, boardRepository) {
            verify(boardFeedPort).deleteFeeds(BOARD_ID)
            verify(boardRepository).delete(any())
        }
        verify(boardRepository, never()).existsById(any())
    }

    @Test
    @DisplayName("없는 게시판은 글 수를 센 뒤 BO001이다")
    fun `없는 게시판`() {
        whenever(boardRepository.findById(BoardId.of(BOARD_ID))).thenReturn(null)

        assertCode(DeleteBoardCommand(BOARD_ID, null, null), BoardErrorCode.BOARD_NOT_FOUND)
        verify(boardFeedPort).countByBoardId(BOARD_ID)
    }

    @Test
    @DisplayName("글이 있으면 처리 방식 없음 BO301, MOVE 대상 없음 BO102, 자기 자신 BO101, 없는 대상 BO102이고 쓰기가 없다")
    fun `처리 방식 오류`() {
        whenever(boardFeedPort.countByBoardId(BOARD_ID)).thenReturn(1)
        whenever(boardRepository.findById(BoardId.of(BOARD_ID))).thenReturn(board(BOARD_ID))
        whenever(boardRepository.existsById(BoardId.of(MISSING_ID))).thenReturn(false)

        assertCode(DeleteBoardCommand(BOARD_ID, null, TARGET_ID), BoardErrorCode.BOARD_HAS_FEEDS)
        assertCode(DeleteBoardCommand(BOARD_ID, BoardFeedAction.MOVE, null), BoardErrorCode.MOVE_TARGET_BOARD_NOT_FOUND)
        assertCode(DeleteBoardCommand(BOARD_ID, BoardFeedAction.MOVE, BOARD_ID), BoardErrorCode.MOVE_TARGET_SAME_BOARD)
        val missingTarget = DeleteBoardCommand(BOARD_ID, BoardFeedAction.MOVE, MISSING_ID)
        assertCode(missingTarget, BoardErrorCode.MOVE_TARGET_BOARD_NOT_FOUND)

        verify(boardFeedPort, never()).moveFeeds(any(), any())
        verify(boardFeedPort, never()).deleteFeeds(any())
        verify(boardRepository, never()).delete(any())
    }

    private fun assertCode(command: DeleteBoardCommand, code: BoardErrorCode) {
        val exception = assertThrows<BoardException> { useCase.execute(command) }
        assertThat(exception.errorCode).isEqualTo(code)
    }

    private fun board(id: Long): Board =
        Board.reconstitute(BoardId.of(id), "게시판", LOGO, STAMP, STAMP, visibility = ContentVisibility.PUBLIC)

    private companion object {
        const val BOARD_ID = 1L
        const val TARGET_ID = 2L
        const val MISSING_ID = 99L
        const val LOGO = "https://cdn.test/logo.png"
        val STAMP: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
    }
}
