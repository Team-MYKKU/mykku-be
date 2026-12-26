package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.comment.application.dto.CommentResult
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.application.dto.CreateDailyMessageCommentCommand
import com.example.mykku.dailymessage.application.port.input.CreateDailyMessageCommentUseCase
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import com.example.mykku.dailymessage.domain.entity.DailyMessageComment
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import com.example.mykku.dailymessage.exception.DailyMessageException
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.exception.MemberException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class CreateDailyMessageCommentUseCaseImpl(
    private val dailyMessageRepository: DailyMessageRepository,
    private val dailyMessageCommentRepository: DailyMessageCommentRepository,
    private val activityEventPublisher: ActivityEventPublisher,
    private val dailyMessageCommentResultReader: DailyMessageCommentResultReader,
    private val memberRepository: MemberRepository
) : CreateDailyMessageCommentUseCase {

    override fun execute(command: CreateDailyMessageCommentCommand): CommentResult {
        val scope = command.scope.requireViewer()
        validateProfileCompleted(command.memberPk)
        requireVisibleDailyMessage(command.dailyMessageId, scope)
        validateParentCommentExists(command)

        val savedComment = dailyMessageCommentRepository.save(newComment(command))

        activityEventPublisher.publish(ActivityEvent(command.memberPk, ActivityType.COMMENT_CREATE))

        return dailyMessageCommentResultReader.readOne(savedComment, command.memberPk)
    }

    private fun validateProfileCompleted(memberPk: Long) {
        val member = memberRepository.findById(MemberPk.of(memberPk))
            ?: throw MemberException.memberNotFound()
        member.requireProfileCompleted()
    }

    private fun requireVisibleDailyMessage(dailyMessageId: Long, scope: ViewerScope) {
        val dailyMessage = dailyMessageRepository.findById(DailyMessageId.of(dailyMessageId))
            ?: throw DailyMessageException.dailyMessageNotFound()
        dailyMessage.requireVisibleTo(scope)
    }

    private fun validateParentCommentExists(command: CreateDailyMessageCommentCommand) {
        val parentCommentId = command.parentCommentId ?: return

        val parentComment = dailyMessageCommentRepository.findByIdAndDailyMessageId(
            DailyMessageCommentId.of(parentCommentId),
            DailyMessageId.of(command.dailyMessageId)
        ) ?: throw DailyMessageException.dailyMessageCommentNotFound()

        if (parentComment.parentCommentId != null) {
            throw DailyMessageException.replyDepthExceeded()
        }
    }

    private fun newComment(command: CreateDailyMessageCommentCommand): DailyMessageComment {
        return DailyMessageComment.create(
            dailyMessageId = DailyMessageId.of(command.dailyMessageId),
            memberPk = command.memberPk,
            content = command.content,
            parentCommentId = command.parentCommentId?.let(DailyMessageCommentId::of)
        )
    }
}
