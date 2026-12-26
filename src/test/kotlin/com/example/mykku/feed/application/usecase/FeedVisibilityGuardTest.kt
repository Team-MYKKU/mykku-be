package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.feed.exception.FeedException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@DisplayName("피드는 게시판을 따른다 - 피드·댓글 공개 판정 단위 테스트")
class FeedVisibilityGuardTest {

    private val boardRepository: BoardRepository = mock()
    private val feedCommentRepository: FeedCommentRepository = mock()
    private val guard = FeedVisibilityGuard(boardRepository, feedCommentRepository)

    @Test
    @DisplayName("보이는 게시판이면 그 게시판을 돌려주고, 보는 범위 밖이면 없는 피드와 같은 FEED_NOT_FOUND다")
    fun `게시판 판정`() {
        whenever(boardRepository.findById(BoardId(BOARD_ID))).thenReturn(board(ContentVisibility.TESTER_ONLY))

        assertThat(guard.requireVisibleBoard(feed(), ViewerScope.TESTER)?.id).isEqualTo(BoardId(BOARD_ID))
        val exception = assertThrows<FeedException> { guard.requireVisibleBoard(feed(), ViewerScope.GENERAL) }
        assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_NOT_FOUND)
    }

    @Test
    @DisplayName("게시판이 없는 고아 피드는 보이는 것으로 보고 null을 돌려준다(지금 경로대로 간다)")
    fun `고아 피드는 보인다`() {
        assertThat(guard.requireVisibleBoard(feed(), ViewerScope.GENERAL)).isNull()
    }

    @Test
    @DisplayName("숨김 게시판 id 집합 판정 - 피드 게시판이 집합에 있으면 FEED_NOT_FOUND, 없으면(고아 포함) 읽은 집합을 그대로 돌려준다")
    fun `숨김 게시판 id 집합 판정`() {
        val hidden = setOf(BoardId(BOARD_ID), BoardId(OTHER_BOARD_ID))
        whenever(boardRepository.findIdsHiddenFrom(ViewerScope.GENERAL.visibilities)).thenReturn(hidden)
        whenever(boardRepository.findIdsHiddenFrom(ViewerScope.TESTER.visibilities)).thenReturn(setOf(BoardId(9L)))

        val exception = assertThrows<FeedException> { guard.requireNotOnHiddenBoard(feed(), ViewerScope.GENERAL) }

        assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_NOT_FOUND)
        assertThat(guard.requireNotOnHiddenBoard(feed(), ViewerScope.TESTER)).containsExactly(BoardId(9L))
    }

    @Test
    @DisplayName("댓글은 게시판 공개 상태로 판정하고, 범위 밖이면 FEED_COMMENT_NOT_FOUND, 공개 상태를 못 읽는 고아 댓글은 보인다")
    fun `댓글 판정`() {
        whenever(feedCommentRepository.findBoardVisibilityByCommentId(HIDDEN)).thenReturn(ContentVisibility.PRIVATE)
        whenever(feedCommentRepository.findBoardVisibilityByCommentId(OPEN)).thenReturn(ContentVisibility.PUBLIC)

        val exception = assertThrows<FeedException> { guard.requireVisibleComment(HIDDEN, ViewerScope.TESTER) }

        assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_COMMENT_NOT_FOUND)
        assertThat(guard.isCommentVisible(OPEN, ViewerScope.GENERAL)).isTrue()
        assertThat(guard.isCommentVisible(FeedCommentId(3L), ViewerScope.GENERAL)).isTrue()
    }

    private fun feed(): Feed = Feed.reconstitute(
        id = 10L, title = "글", content = "본문", likeCount = 0, commentCount = 0, boardId = BOARD_ID,
        memberPk = 1L, createdAt = AT, updatedAt = AT
    )

    private fun board(visibility: ContentVisibility): Board =
        Board.reconstitute(BoardId(BOARD_ID), "게시판", "logo.png", AT, AT, visibility = visibility)

    private companion object {
        const val BOARD_ID = 5L
        const val OTHER_BOARD_ID = 6L
        val HIDDEN = FeedCommentId(1L)
        val OPEN = FeedCommentId(2L)
        val AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
