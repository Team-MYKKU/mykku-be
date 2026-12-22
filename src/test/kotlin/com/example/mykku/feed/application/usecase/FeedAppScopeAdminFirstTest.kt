package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.feed.application.dto.GetFeedCommentsQuery
import com.example.mykku.feed.application.dto.GetFeedDetailQuery
import com.example.mykku.feed.application.dto.GetPinnedFeedsQuery
import com.example.mykku.feed.application.dto.GetPopularFeedsQuery
import com.example.mykku.feed.application.dto.ListFeedsQuery
import com.example.mykku.feed.application.dto.SearchBoardFeedsQuery
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.application.port.output.FeedSearchRepository
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.springframework.data.domain.PageRequest

@DisplayName("앱 전용 피드 조회 포트는 ADMIN 범위를 저장소를 읽기 전에 거부한다(없는 게시판·피드여도 BO001·FD001이 아니다)")
class FeedAppScopeAdminFirstTest {

    private val boardRepository: BoardRepository = mock()
    private val feedRepository: FeedRepository = mock()
    private val feedCommentRepository: FeedCommentRepository = mock()
    private val feedSearchRepository: FeedSearchRepository = mock()

    @Test
    @DisplayName("게시판 피드 목록")
    fun `게시판 피드 목록`() {
        val useCase = ListFeedsUseCaseImpl(feedRepository, boardRepository, mock(), mock())

        assertThrows<IllegalStateException> { useCase.execute(ListFeedsQuery(BOARD_ID, null, PAGE, ADMIN)) }

        verifyNoInteractions(boardRepository, feedRepository)
    }

    @Test
    @DisplayName("게시판 인기 피드")
    fun `게시판 인기 피드`() {
        val useCase = GetPopularFeedsUseCaseImpl(feedRepository, boardRepository, mock())

        assertThrows<IllegalStateException> { useCase.execute(GetPopularFeedsQuery(BOARD_ID, null, ADMIN)) }

        verifyNoInteractions(boardRepository, feedRepository)
    }

    @Test
    @DisplayName("게시판 고정 피드")
    fun `게시판 고정 피드`() {
        val useCase = GetPinnedFeedsUseCaseImpl(boardRepository, mock(), mock())

        assertThrows<IllegalStateException> { useCase.execute(GetPinnedFeedsQuery(BOARD_ID, null, ADMIN)) }

        verifyNoInteractions(boardRepository)
    }

    @Test
    @DisplayName("게시판 안 검색")
    fun `게시판 안 검색`() {
        val useCase = SearchBoardFeedsUseCaseImpl(feedSearchRepository, boardRepository, mock())

        assertThrows<IllegalStateException> {
            useCase.execute(SearchBoardFeedsQuery("ive", BOARD_ID, null, PAGE, ADMIN))
        }

        verifyNoInteractions(boardRepository, feedSearchRepository)
    }

    @Test
    @DisplayName("피드 상세")
    fun `피드 상세`() {
        val useCase = GetFeedDetailUseCaseImpl(feedRepository, mock(), mock(), mock(), mock(), mock())

        assertThrows<IllegalStateException> { useCase.execute(GetFeedDetailQuery(FEED_ID, null, ADMIN)) }

        verifyNoInteractions(feedRepository)
    }

    @Test
    @DisplayName("피드 댓글 목록")
    fun `피드 댓글 목록`() {
        val useCase = GetFeedCommentsUseCaseImpl(feedRepository, feedCommentRepository, mock(), mock(), mock())

        assertThrows<IllegalStateException> { useCase.execute(GetFeedCommentsQuery(FEED_ID, null, PAGE, ADMIN)) }

        verifyNoInteractions(feedRepository, feedCommentRepository)
    }

    private companion object {
        const val BOARD_ID = 3L
        const val FEED_ID = 42L
        val ADMIN = ViewerScope.ADMIN
        val PAGE: PageRequest = PageRequest.of(0, 20)
    }
}
