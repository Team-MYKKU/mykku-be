package com.example.mykku.feed.application.usecase

import com.example.mykku.board.domain.entity.Board
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import org.springframework.stereotype.Component

@Component
class PinnedFeedReader(
    private val feedRepository: FeedRepository
) {

    fun read(board: Board): Feed? {
        val pinnedFeedId = board.pinnedFeedId ?: return null
        return feedRepository.findById(FeedId.of(pinnedFeedId))?.takeIf { it.boardId == board.id.value }
    }
}
