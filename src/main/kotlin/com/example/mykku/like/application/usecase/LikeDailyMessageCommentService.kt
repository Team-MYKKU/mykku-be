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
import com.example.mykku.like.application.port.output.LikeDailyMessageCommentPort
import com.example.mykku.like.domain.entity.LikeDailyMessageCommentEntity
import com.example.mykku.like.exception.LikeException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class LikeDailyMessageCommentService(
    private val likeDailyMessageCommentPort: LikeDailyMessageCommentPort,
    private val dailyMessageCommentRepository: DailyMessageCommentRepository,
    private val activityEventPublisher: ActivityEventPublisher
) : LikeDailyMessageCommentUseCase {

    @Transactional
    override fun likeDailyMessageComment(command: LikeDailyMessageCommentCommand): LikeDailyMessageCommentResult {
        validateNotAlreadyLiked(command.memberId, command.dailyMessageCommentId)
        validateDailyMessageCommentExists(command.dailyMessageCommentId)

        val likeDailyMessageComment = LikeDailyMessageCommentEntity.create(
            memberId = command.memberId,
            dailyMessageCommentId = command.dailyMessageCommentId
        )

        val saved = likeDailyMessageCommentPort.save(likeDailyMessageComment)

        activityEventPublisher.publish(ActivityEvent(command.memberId, ActivityType.LIKE_PRESS))

        return LikeDailyMessageCommentResult(
            id = saved.requireId().value,
            memberId = saved.memberId,
            dailyMessageCommentId = saved.dailyMessageCommentId
        )
    }

    @Transactional
    override fun unlikeDailyMessageComment(command: UnlikeDailyMessageCommentCommand) {
        validateAlreadyLiked(command.memberId, command.dailyMessageCommentId)
        likeDailyMessageCommentPort.deleteByMemberIdAndDailyMessageCommentId(
            command.memberId,
            command.dailyMessageCommentId
        )
    }

    private fun validateNotAlreadyLiked(memberId: Long, dailyMessageCommentId: Long) {
        if (likeDailyMessageCommentPort.existsByMemberIdAndDailyMessageCommentId(memberId, dailyMessageCommentId)) {
            throw LikeException.likeDailyMessageCommentAlreadyLiked()
        }
    }

    private fun validateDailyMessageCommentExists(dailyMessageCommentId: Long) {
        dailyMessageCommentRepository.findById(DailyMessageCommentId.of(dailyMessageCommentId))
            ?: throw DailyMessageException.dailyMessageCommentNotFound()
    }

    private fun validateAlreadyLiked(memberId: Long, dailyMessageCommentId: Long) {
        if (!likeDailyMessageCommentPort.existsByMemberIdAndDailyMessageCommentId(memberId, dailyMessageCommentId)) {
            throw LikeException.likeDailyMessageCommentNotFound()
        }
    }
}
