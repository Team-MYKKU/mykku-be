package com.example.mykku.like.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.common.domain.vo.ViewerScope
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
        val scope = command.scope.requireViewer()
        requireNotLiked(command.memberPk, command.dailyMessageCommentId)
        requireVisibleDailyMessageComment(command.dailyMessageCommentId, scope)

        val likeDailyMessageComment = LikeDailyMessageCommentEntity.create(
            memberPk = command.memberPk,
            dailyMessageCommentId = command.dailyMessageCommentId
        )

        val saved = likeDailyMessageCommentRepository.save(likeDailyMessageComment)

        activityEventPublisher.publish(ActivityEvent(command.memberPk, ActivityType.LIKE_PRESS))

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
        val deleted = likeDailyMessageCommentRepository.deleteByMemberIdAndDailyMessageCommentId(
            command.memberPk,
            command.dailyMessageCommentId
        )
        if (deleted == 0) {
            throw LikeException.likeDailyMessageCommentNotFound()
        }
    }

    private fun requireNotLiked(memberPk: Long, dailyMessageCommentId: Long) {
        if (
            likeDailyMessageCommentRepository.existsByMemberIdAndDailyMessageCommentId(memberPk, dailyMessageCommentId)
        ) {
            throw LikeException.likeDailyMessageCommentAlreadyLiked()
        }
    }

    private fun requireVisibleDailyMessageComment(dailyMessageCommentId: Long, scope: ViewerScope) {
        val id = DailyMessageCommentId.of(dailyMessageCommentId)
        dailyMessageCommentRepository.findById(id) ?: throw DailyMessageException.dailyMessageCommentNotFound()
        val visibility = dailyMessageCommentRepository.findDailyMessageVisibilityByCommentId(id) ?: return
        if (!scope.canSee(visibility)) throw DailyMessageException.dailyMessageCommentNotFound()
    }
}
