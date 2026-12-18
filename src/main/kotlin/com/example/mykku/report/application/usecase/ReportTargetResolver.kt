package com.example.mykku.report.application.usecase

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
    private val dailyMessageCommentRepository: DailyMessageCommentRepository
) {

    fun resolveAuthorPk(targetType: ReportTargetType, targetId: Long): Long? {
        return when (targetType) {
            ReportTargetType.FEED -> resolveFeedAuthorPk(targetId)
            ReportTargetType.FEED_COMMENT -> resolveFeedCommentAuthorPk(targetId)
            ReportTargetType.DAILY_MESSAGE_COMMENT -> resolveDailyMessageCommentAuthorPk(targetId)
        }
    }

    private fun resolveFeedAuthorPk(targetId: Long): Long? {
        val feed = feedRepository.findById(FeedId.of(targetId)) ?: throw ReportException.targetNotFound()
        return feed.memberPk
    }

    private fun resolveFeedCommentAuthorPk(targetId: Long): Long? {
        val comment = feedCommentRepository.findById(FeedCommentId.of(targetId))
            ?: throw ReportException.targetNotFound()
        return comment.memberPk
    }

    private fun resolveDailyMessageCommentAuthorPk(targetId: Long): Long? {
        val comment = dailyMessageCommentRepository.findById(DailyMessageCommentId.of(targetId))
            ?: throw ReportException.targetNotFound()
        return comment.memberId
    }
}
