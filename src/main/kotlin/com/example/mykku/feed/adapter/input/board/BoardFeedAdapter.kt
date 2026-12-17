package com.example.mykku.feed.adapter.input.board

import com.example.mykku.board.application.port.output.BoardFeedPort
import com.example.mykku.feed.application.port.input.CountFeedsByBoardsUseCase
import com.example.mykku.feed.application.port.input.DeleteFeedsByBoardUseCase
import com.example.mykku.feed.application.port.input.MoveFeedsToBoardUseCase
import org.springframework.stereotype.Component

@Component
class BoardFeedAdapter(
    private val countFeedsByBoardsUseCase: CountFeedsByBoardsUseCase,
    private val moveFeedsToBoardUseCase: MoveFeedsToBoardUseCase,
    private val deleteFeedsByBoardUseCase: DeleteFeedsByBoardUseCase
) : BoardFeedPort {

    override fun countByBoardId(boardId: Long): Int =
        countFeedsByBoardsUseCase.execute(listOf(boardId))[boardId] ?: 0

    override fun moveFeeds(fromBoardId: Long, toBoardId: Long) {
        moveFeedsToBoardUseCase.execute(fromBoardId, toBoardId)
    }

    override fun deleteFeeds(boardId: Long) {
        deleteFeedsByBoardUseCase.execute(boardId)
    }
}
