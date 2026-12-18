package com.example.mykku.like.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.like.application.dto.LikeFeedCommentCommand
import com.example.mykku.like.application.dto.LikeFeedCommentResult
import com.example.mykku.like.application.dto.UnlikeFeedCommentCommand
import com.example.mykku.like.application.port.input.LikeFeedCommentUseCase
import com.example.mykku.like.application.port.output.LikeFeedCommentRepository
import com.example.mykku.like.domain.entity.LikeFeedCommentEntity
import com.example.mykku.like.exception.LikeException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class LikeFeedCommentUseCaseImpl(
    private val likeFeedCommentRepository: LikeFeedCommentRepository,
    private val feedCommentRepository: FeedCommentRepository,
    private val activityEventPublisher: ActivityEventPublisher
) : LikeFeedCommentUseCase {

    @Transactional
    override fun likeFeedComment(command: LikeFeedCommentCommand): LikeFeedCommentResult {
        requireNotLiked(command.memberId, command.feedCommentId)
        validateFeedCommentExists(command.feedCommentId)

        val likeFeedComment = LikeFeedCommentEntity.create(
            memberId = command.memberId,
            feedCommentId = command.feedCommentId
        )

        val saved = likeFeedCommentRepository.save(likeFeedComment)

        activityEventPublisher.publish(ActivityEvent(command.memberId, ActivityType.LIKE_PRESS))

        return toResult(saved)
    }

    private fun toResult(saved: LikeFeedCommentEntity): LikeFeedCommentResult {
        return LikeFeedCommentResult(
            id = saved.requireId().value,
            feedCommentId = saved.feedCommentId
        )
    }

    @Transactional
    override fun unlikeFeedComment(command: UnlikeFeedCommentCommand) {
        requireLiked(command.memberId, command.feedCommentId)
        likeFeedCommentRepository.deleteByMemberIdAndFeedCommentId(command.memberId, command.feedCommentId)
    }

    private fun requireNotLiked(memberId: Long, feedCommentId: Long) {
        if (likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(memberId, feedCommentId)) {
            throw LikeException.likeFeedCommentAlreadyLiked()
        }
    }

    private fun validateFeedCommentExists(feedCommentId: Long) {
        feedCommentRepository.findById(FeedCommentId.of(feedCommentId)) ?: throw FeedException.feedCommentNotFound()
    }

    private fun requireLiked(memberId: Long, feedCommentId: Long) {
        if (!likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(memberId, feedCommentId)) {
            throw LikeException.likeFeedCommentNotFound()
        }
    }
}
