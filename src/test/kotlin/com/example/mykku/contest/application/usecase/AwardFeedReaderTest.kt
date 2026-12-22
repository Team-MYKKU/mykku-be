package com.example.mykku.contest.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@DisplayName("수상 피드 읽기 - 숨김 게시판 피드는 없는 피드와 구별해 따로 센다(CT2~CT4)")
class AwardFeedReaderTest {

    private val feedRepository: FeedRepository = mock()
    private val boardRepository: BoardRepository = mock()
    private val reader = AwardFeedReader(feedRepository, boardRepository)

    @Test
    @DisplayName("읽은 피드를 숨김 게시판 여부로 나누고, 숨김 피드는 보이는 피드에서 빠지지만 숨김으로 표시된다")
    fun `숨김과 보임을 나눈다`() {
        whenever(feedRepository.findAllByIds(IDS)).thenReturn(listOf(feed(1, PUBLIC_BOARD), feed(2, HIDDEN_BOARD)))
        whenever(boardRepository.findIdsHiddenFrom(ViewerScope.GENERAL.visibilities)).thenReturn(setOf(HIDDEN))

        val feeds = reader.read(IDS, ViewerScope.GENERAL)

        assertThat(feeds.visibleFeed(1)?.title).isEqualTo("글1")
        assertThat(listOf(feeds.visibleFeed(2), feeds.visibleFeed(3))).containsOnlyNulls()
        assertThat(listOf(feeds.isHidden(2), feeds.isHidden(3))).containsExactly(true, false)
    }

    @Test
    @DisplayName("숨김 게시판이 없으면 숨김 피드 id를 찾는 쿼리를 돌지 않는다")
    fun `숨김 게시판이 없으면 피드 쿼리가 없다`() {
        whenever(boardRepository.findIdsHiddenFrom(ViewerScope.GENERAL.visibilities)).thenReturn(emptySet())

        assertThat(reader.hiddenFeedIds(IDS, ViewerScope.GENERAL)).isEmpty()

        verifyNoInteractions(feedRepository)
    }

    @Test
    @DisplayName("숨김 게시판이 있으면 그 게시판에 속한 피드 id만 돌려준다")
    fun `숨김 피드 id`() {
        whenever(boardRepository.findIdsHiddenFrom(ViewerScope.GENERAL.visibilities)).thenReturn(setOf(HIDDEN))
        whenever(feedRepository.findIdsInBoards(IDS, setOf(HIDDEN))).thenReturn(setOf(FeedId(2)))

        assertThat(reader.hiddenFeedIds(IDS, ViewerScope.GENERAL)).containsExactly(FeedId(2))
        verify(feedRepository).findIdsInBoards(IDS, setOf(HIDDEN))
    }

    private fun feed(id: Long, boardId: Long): Feed = Feed.reconstitute(id, "글$id", "내용", 0, 0, boardId, 7L, AT, AT)

    private companion object {
        const val PUBLIC_BOARD = 1L
        const val HIDDEN_BOARD = 2L
        val HIDDEN = BoardId(HIDDEN_BOARD)
        val IDS = listOf(FeedId(1), FeedId(2), FeedId(3))
        val AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
