package com.example.mykku.report.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.report.domain.vo.ReportTargetType
import com.example.mykku.report.exception.ReportException
import org.springframework.stereotype.Component

@Component
class ReportTargetResolver(
    private val feedRepository: FeedRepository,
    private val feedCommentRepository: FeedCommentRepository,
    private val dailyMessageCommentRepository: DailyMessageCommentRepository,
    private val boardRepository: BoardRepository
) {

    fun resolveAuthorPk(targetType: ReportTargetType, targetId: Long, scope: ViewerScope): Long? {
        return when (targetType) {
            ReportTargetType.FEED -> resolveFeedAuthorPk(targetId, scope)
            ReportTargetType.FEED_COMMENT -> resolveFeedCommentAuthorPk(targetId, scope)
            ReportTargetType.DAILY_MESSAGE_COMMENT -> resolveDailyMessageCommentAuthorPk(targetId, scope)
        }
    }

    private fun resolveFeedAuthorPk(targetId: Long, scope: ViewerScope): Long? {
        val feed = feedRepository.findById(FeedId.of(targetId)) ?: throw ReportException.targetNotFound()
        val board = boardRepository.findById(BoardId(feed.boardId))
        if (board?.isVisibleTo(scope) == false) throw ReportException.targetNotFound()
        return feed.memberPk
    }

    private fun resolveFeedCommentAuthorPk(targetId: Long, scope: ViewerScope): Long? {
        val id = FeedCommentId.of(targetId)
        val comment = feedCommentRepository.findById(id) ?: throw ReportException.targetNotFound()
        val visibility = feedCommentRepository.findBoardVisibilityByCommentId(id)
        if (visibility != null && !scope.canSee(visibility)) throw ReportException.targetNotFound()
        return comment.memberPk
    }

    private fun resolveDailyMessageCommentAuthorPk(targetId: Long, scope: ViewerScope): Long? {
        val id = DailyMessageCommentId.of(targetId)
        val comment = dailyMessageCommentRepository.findById(id) ?: throw ReportException.targetNotFound()
        val visibility = dailyMessageCommentRepository.findDailyMessageVisibilityByCommentId(id)
        if (visibility != null && !scope.canSee(visibility)) throw ReportException.targetNotFound()
        return comment.memberPk
    }
}
