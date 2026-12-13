package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.application.port.output.FeedTagRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.image.ImageCleanupPort
import com.example.mykku.like.application.port.output.LikeFeedCommentPort
import com.example.mykku.like.application.port.output.LikeFeedPort
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import java.time.LocalDateTime

@DisplayName("FeedCascadeDeleter의 고정 글 해제 단위 테스트")
class FeedCascadeDeleterPinTest {

    private val boardRepository: BoardRepository = mock()
    private val feedRepository: FeedRepository = mock()
    private val deleter = FeedCascadeDeleter(
        boardRepository,
        feedRepository,
        mock<FeedImageRepository>(),
        mock<FeedTagRepository>(),
        mock<FeedCommentRepository>(),
        mock<LikeFeedPort>(),
        mock<LikeFeedCommentPort>(),
        mock<ContestParticipationRepository>(),
        mock<ContestWinnerRepository>(),
        mock<ImageCleanupPort>()
    )

    @Test
    @DisplayName("글을 지우기 전에 그 글을 고정한 게시판의 고정을 먼저 푼다(DB FK의 SET NULL에만 기대지 않는다)")
    fun `글을 지우기 전에 고정을 푼다`() {
        val feed = Feed.reconstitute(FEED_ID, "공지", "본문", 0, 0, BOARD_ID, null, NOW, NOW)

        deleter.deleteFeed(feed)

        inOrder(boardRepository, feedRepository) {
            verify(boardRepository).clearPinnedFeed(FEED_ID)
            verify(feedRepository).delete(feed)
        }
    }

    private companion object {
        const val FEED_ID = 10L
        const val BOARD_ID = 3L
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
