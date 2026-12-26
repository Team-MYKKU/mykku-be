package com.example.mykku.contest.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import org.springframework.stereotype.Component

@Component
class AwardFeedReader(
    private val feedRepository: FeedRepository,
    private val boardRepository: BoardRepository
) {

    fun read(feedIds: List<FeedId>, scope: ViewerScope): AwardFeeds {
        val feeds = feedRepository.findAllByIds(feedIds)
        val hiddenBoardIds = boardRepository.findIdsHiddenFrom(scope.visibilities)
        val (hidden, visible) = feeds.partition { BoardId(it.boardId) in hiddenBoardIds }
        val hiddenIds = hidden.mapTo(HashSet()) { it.requireId().value }
        return AwardFeeds(visible.associateBy { it.requireId().value }, hiddenIds)
    }

    fun hiddenFeedIds(feedIds: List<FeedId>, scope: ViewerScope): Set<FeedId> {
        val hiddenBoardIds = boardRepository.findIdsHiddenFrom(scope.visibilities)
        if (hiddenBoardIds.isEmpty()) return emptySet()
        return feedRepository.findIdsInBoards(feedIds, hiddenBoardIds)
    }
}

class AwardFeeds(
    private val visible: Map<Long, Feed>,
    private val hiddenIds: Set<Long>
) {
    fun visibleFeed(feedId: Long): Feed? = visible[feedId]

    fun isHidden(feedId: Long): Boolean = feedId in hiddenIds
}
