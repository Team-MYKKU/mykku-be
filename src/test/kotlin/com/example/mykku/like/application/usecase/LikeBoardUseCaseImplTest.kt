package com.example.mykku.like.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.board.exception.BoardException
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.like.application.dto.GetLikedBoardsQuery
import com.example.mykku.like.application.dto.LikeBoardCommand
import com.example.mykku.like.application.dto.LikeBoardInfoResult
import com.example.mykku.like.application.dto.LikeBoardResult
import com.example.mykku.like.application.dto.UnlikeBoardCommand
import com.example.mykku.like.application.port.output.LikeBoardRepository
import com.example.mykku.like.application.port.output.LikedBoard
import com.example.mykku.like.domain.entity.LikeBoardEntity
import com.example.mykku.like.exception.LikeErrorCode
import com.example.mykku.like.exception.LikeException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.Mockito.lenient
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.same
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("게시판 즐겨찾기 서비스 단위 테스트")
class LikeBoardUseCaseImplTest {

    @Mock
    private lateinit var likeBoardRepository: LikeBoardRepository

    @Mock
    private lateinit var boardRepository: BoardRepository

    @InjectMocks
    private lateinit var likeBoardService: LikeBoardUseCaseImpl

    @Test
    @DisplayName("게시판 즐겨찾기 - 즐겨찾기가 없으면 저장한다")
    fun `likeBoard - 즐겨찾기가 없으면 회원 ID와 게시판 ID를 담아 save하고 저장된 id를 돌려준다`() {
        whenever(likeBoardRepository.existsByMemberIdAndBoardId(MEMBER_ID, BOARD_ID)).thenReturn(false)
        whenever(boardRepository.findById(BoardId.of(BOARD_ID))).thenReturn(mock())
        whenever(likeBoardRepository.save(any())).thenReturn(savedLike())

        val result = likeBoardService.likeBoard(command())

        val saved = argumentCaptor<LikeBoardEntity>().apply { verify(likeBoardRepository).save(capture()) }.firstValue
        assertThat(saved.memberPk to saved.boardId).isEqualTo(MEMBER_ID to BOARD_ID)
        assertThat(result).isEqualTo(LikeBoardResult(id = LIKE_ID, boardId = BOARD_ID))
    }

    @Test
    @DisplayName("게시판 즐겨찾기 - 이미 즐겨찾기한 게시판")
    fun `likeBoard - 이미 즐겨찾기했으면 LIKE_BOARD_ALREADY_LIKED이고 save를 부르지 않는다`() {
        whenever(likeBoardRepository.existsByMemberIdAndBoardId(MEMBER_ID, BOARD_ID)).thenReturn(true)

        val exception = assertThrows<LikeException> {
            likeBoardService.likeBoard(command())
        }

        assertThat(exception.errorCode).isEqualTo(LikeErrorCode.LIKE_BOARD_ALREADY_LIKED)
        verify(likeBoardRepository, never()).save(any())
        verifyNoInteractions(boardRepository)
    }

    @Test
    @DisplayName("게시판 즐겨찾기 - 없는 게시판")
    fun `likeBoard - 중복이 아니고 게시판이 없으면 BOARD_NOT_FOUND이고 save를 부르지 않는다`() {
        whenever(likeBoardRepository.existsByMemberIdAndBoardId(MEMBER_ID, BOARD_ID)).thenReturn(false)

        val exception = assertThrows<BoardException> {
            likeBoardService.likeBoard(command())
        }

        assertThat(exception.errorCode).isEqualTo(BoardErrorCode.BOARD_NOT_FOUND)
        verify(likeBoardRepository, never()).save(any())
    }

    @Test
    @DisplayName("게시판 즐겨찾기 해제 - 즐겨찾기하지 않은 게시판")
    fun `unlikeBoard - 회원 ID와 게시판 ID로 지운 행이 없으면 LIKE_BOARD_NOT_FOUND이다`() {
        whenever(likeBoardRepository.deleteByMemberIdAndBoardId(MEMBER_ID, BOARD_ID)).thenReturn(0)

        val exception = assertThrows<LikeException> {
            likeBoardService.unlikeBoard(UnlikeBoardCommand(memberPk = MEMBER_ID, boardId = BOARD_ID))
        }

        assertThat(exception.errorCode).isEqualTo(LikeErrorCode.LIKE_BOARD_NOT_FOUND)
        verifyNoMoreInteractions(likeBoardRepository)
        verifyNoInteractions(boardRepository)
    }

    @Test
    @DisplayName("게시판 즐겨찾기 해제 - 정상 케이스")
    fun `unlikeBoard - 존재 확인 없이 회원 ID와 게시판 ID로 한 번 지우고 지운 행이 있으면 끝난다`() {
        whenever(likeBoardRepository.deleteByMemberIdAndBoardId(MEMBER_ID, BOARD_ID)).thenReturn(1)

        likeBoardService.unlikeBoard(UnlikeBoardCommand(memberPk = MEMBER_ID, boardId = BOARD_ID))

        verify(likeBoardRepository).deleteByMemberIdAndBoardId(MEMBER_ID, BOARD_ID)
        verifyNoMoreInteractions(likeBoardRepository)
        verifyNoInteractions(boardRepository)
    }

    @Test
    @DisplayName("즐겨찾기 목록 - 컨트롤러가 만든 Pageable을 그대로 넘기고 행을 id·title·logo 결과로 바꾼다")
    fun `getLikedBoards - Query의 Pageable을 포트에 그대로 넘긴다`() {
        val pageable = PageRequest.of(2, 5, Sort.by(Sort.Direction.DESC, "createdAt"))
        val hidden = setOf(BoardId(9L))
        whenever(boardRepository.findIdsHiddenFrom(ViewerScope.GENERAL.visibilities)).thenReturn(hidden)
        whenever(likeBoardRepository.findAllByMemberPkExcludingBoards(eq(MEMBER_ID), eq(hidden), same(pageable)))
            .thenReturn(PageImpl(listOf(LikedBoard(LIKE_ID, "게시판", "logo.png")), pageable, 11))

        val page = likeBoardService.getLikedBoards(GetLikedBoardsQuery(MEMBER_ID, pageable, ViewerScope.GENERAL))

        assertThat(page.content).containsExactly(LikeBoardInfoResult(LIKE_ID, "게시판", "logo.png"))
        assertThat(page.pageable to page.totalElements).isEqualTo(pageable to 11L)
        verify(likeBoardRepository).findAllByMemberPkExcludingBoards(eq(MEMBER_ID), eq(hidden), same(pageable))
    }

    @Test
    @DisplayName("게시판 즐겨찾기 - 보는 범위 밖 게시판은 없는 게시판과 같은 BOARD_NOT_FOUND이고 save를 부르지 않는다")
    fun `likeBoard - 범위 밖 게시판은 BOARD_NOT_FOUND`() {
        whenever(likeBoardRepository.existsByMemberIdAndBoardId(MEMBER_ID, BOARD_ID)).thenReturn(false)
        whenever(boardRepository.findById(BoardId.of(BOARD_ID))).thenReturn(board(ContentVisibility.TESTER_ONLY))

        val exception = assertThrows<BoardException> { likeBoardService.likeBoard(command()) }

        assertThat(exception.errorCode).isEqualTo(BoardErrorCode.BOARD_NOT_FOUND)
        verify(likeBoardRepository, never()).save(any())
    }

    @Test
    @DisplayName("앱 전용 포트라 어드민 보는 범위를 넘기면 저장소를 읽기 전에 IllegalStateException이다(이미 즐겨찾기한 게시판이어도 같다)")
    fun `likeBoard - 어드민 범위 거부`() {
        lenient().whenever(likeBoardRepository.existsByMemberIdAndBoardId(MEMBER_ID, BOARD_ID)).thenReturn(true)
        lenient().whenever(boardRepository.findById(BoardId.of(BOARD_ID))).thenReturn(board(ContentVisibility.PUBLIC))

        assertThrows<IllegalStateException> { likeBoardService.likeBoard(command(ViewerScope.ADMIN)) }

        verifyNoInteractions(likeBoardRepository, boardRepository)
    }

    private fun command(scope: ViewerScope = ViewerScope.GENERAL) =
        LikeBoardCommand(memberPk = MEMBER_ID, boardId = BOARD_ID, scope = scope)

    private fun board(visibility: ContentVisibility): Board =
        Board.reconstitute(BoardId.of(BOARD_ID), "게시판", "logo.png", SAVED_AT, SAVED_AT, visibility = visibility)

    private fun savedLike(): LikeBoardEntity =
        LikeBoardEntity.reconstitute(
            id = LIKE_ID,
            memberPk = MEMBER_ID,
            boardId = BOARD_ID,
            createdAt = SAVED_AT,
            updatedAt = SAVED_AT
        )

    private companion object {
        const val MEMBER_ID = 7L
        const val BOARD_ID = 45L
        const val LIKE_ID = 103L
        val SAVED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 15, 12, 0)
    }
}
