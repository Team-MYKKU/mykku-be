package com.example.mykku.like.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.dailymessage.exception.DailyMessageException
import com.example.mykku.like.application.dto.LikeDailyMessageCommentCommand
import com.example.mykku.like.application.dto.LikeDailyMessageCommentResult
import com.example.mykku.like.application.dto.UnlikeDailyMessageCommentCommand
import com.example.mykku.like.application.port.input.LikeDailyMessageCommentUseCase
import com.example.mykku.like.application.port.output.LikeDailyMessageCommentRepository
import com.example.mykku.like.domain.entity.LikeDailyMessageCommentEntity
import com.example.mykku.like.exception.LikeException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class LikeDailyMessageCommentUseCaseImpl(
    private val likeDailyMessageCommentRepository: LikeDailyMessageCommentRepository,
    private val dailyMessageCommentRepository: DailyMessageCommentRepository,
    private val activityEventPublisher: ActivityEventPublisher
) : LikeDailyMessageCommentUseCase {

    @Transactional
    override fun likeDailyMessageComment(command: LikeDailyMessageCommentCommand): LikeDailyMessageCommentResult {
        requireNotLiked(command.memberId, command.dailyMessageCommentId)
        validateDailyMessageCommentExists(command.dailyMessageCommentId)

        val likeDailyMessageComment = LikeDailyMessageCommentEntity.create(
            memberId = command.memberId,
            dailyMessageCommentId = command.dailyMessageCommentId
        )

        val saved = likeDailyMessageCommentRepository.save(likeDailyMessageComment)

        activityEventPublisher.publish(ActivityEvent(command.memberId, ActivityType.LIKE_PRESS))

        return toResult(saved)
    }

    private fun toResult(saved: LikeDailyMessageCommentEntity): LikeDailyMessageCommentResult {
        return LikeDailyMessageCommentResult(
            id = saved.requireId().value,
            dailyMessageCommentId = saved.dailyMessageCommentId
        )
    }

    @Transactional
    override fun unlikeDailyMessageComment(command: UnlikeDailyMessageCommentCommand) {
        requireLiked(command.memberId, command.dailyMessageCommentId)
        likeDailyMessageCommentRepository.deleteByMemberIdAndDailyMessageCommentId(
            command.memberId,
            command.dailyMessageCommentId
        )
    }

    private fun requireNotLiked(memberId: Long, dailyMessageCommentId: Long) {
        if (
            likeDailyMessageCommentRepository.existsByMemberIdAndDailyMessageCommentId(memberId, dailyMessageCommentId)
        ) {
            throw LikeException.likeDailyMessageCommentAlreadyLiked()
        }
    }

    private fun validateDailyMessageCommentExists(dailyMessageCommentId: Long) {
        dailyMessageCommentRepository.findById(DailyMessageCommentId.of(dailyMessageCommentId))
            ?: throw DailyMessageException.dailyMessageCommentNotFound()
    }

    private fun requireLiked(memberId: Long, dailyMessageCommentId: Long) {
        if (
            !likeDailyMessageCommentRepository.existsByMemberIdAndDailyMessageCommentId(memberId, dailyMessageCommentId)
        ) {
            throw LikeException.likeDailyMessageCommentNotFound()
        }
    }
}
