package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.exception.FeedException
import org.springframework.stereotype.Component

@Component
class FeedVisibilityGuard(
    private val boardRepository: BoardRepository,
    private val feedCommentRepository: FeedCommentRepository
) {

    fun requireVisibleBoard(feed: Feed, scope: ViewerScope): Board? {
        val board = boardRepository.findById(BoardId(feed.boardId))
        if (board?.isVisibleTo(scope) == false) throw FeedException.feedNotFound()
        return board
    }

    fun requireNotOnHiddenBoard(feed: Feed, scope: ViewerScope): Set<BoardId> {
        val hiddenBoardIds = boardRepository.findIdsHiddenFrom(scope.visibilities)
        if (BoardId(feed.boardId) in hiddenBoardIds) throw FeedException.feedNotFound()
        return hiddenBoardIds
    }

    fun requireVisibleComment(commentId: FeedCommentId, scope: ViewerScope) {
        if (!isCommentVisible(commentId, scope)) throw FeedException.feedCommentNotFound()
    }

    fun isCommentVisible(commentId: FeedCommentId, scope: ViewerScope): Boolean {
        val visibility = feedCommentRepository.findBoardVisibilityByCommentId(commentId) ?: return true
        return scope.canSee(visibility)
    }
}
