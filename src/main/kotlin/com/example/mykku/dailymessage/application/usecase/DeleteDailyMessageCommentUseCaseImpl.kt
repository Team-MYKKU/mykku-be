package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.dailymessage.application.dto.DeleteDailyMessageCommentCommand
import com.example.mykku.dailymessage.application.port.input.DeleteDailyMessageCommentUseCase
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.exception.DailyMessageException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class DeleteDailyMessageCommentUseCaseImpl(
    private val dailyMessageCommentRepository: DailyMessageCommentRepository,
    private val dailyMessageCommentVisibility: DailyMessageCommentVisibility
) : DeleteDailyMessageCommentUseCase {

    override fun execute(command: DeleteDailyMessageCommentCommand) {
        val comment = dailyMessageCommentVisibility.findVisible(command.commentId, command.scope.requireViewer())

        if (!comment.isOwnedBy(command.memberPk)) {
            throw DailyMessageException.commentForbiddenAccess()
        }

        dailyMessageCommentRepository.delete(comment)
    }
}
