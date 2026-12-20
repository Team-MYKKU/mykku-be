package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.comment.application.dto.CommentResult
import com.example.mykku.dailymessage.application.dto.UpdateDailyMessageCommentCommand
import com.example.mykku.dailymessage.application.port.input.UpdateDailyMessageCommentUseCase
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.dailymessage.exception.DailyMessageException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class UpdateDailyMessageCommentUseCaseImpl(
    private val dailyMessageCommentRepository: DailyMessageCommentRepository,
    private val dailyMessageCommentResultReader: DailyMessageCommentResultReader
) : UpdateDailyMessageCommentUseCase {

    override fun execute(command: UpdateDailyMessageCommentCommand): CommentResult {
        val comment = dailyMessageCommentRepository.findById(DailyMessageCommentId.of(command.commentId))
            ?: throw DailyMessageException.dailyMessageCommentNotFound()

        if (!comment.isOwnedBy(command.memberPk)) {
            throw DailyMessageException.commentForbiddenAccess()
        }

        val updated = comment.updateContent(command.content)
        dailyMessageCommentRepository.save(updated)
        return dailyMessageCommentResultReader.readOne(updated, command.memberPk)
    }
}
