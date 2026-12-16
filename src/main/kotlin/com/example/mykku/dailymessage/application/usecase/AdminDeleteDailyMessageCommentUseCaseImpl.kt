package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.comment.application.usecase.CommentSubtree
import com.example.mykku.dailymessage.application.port.input.AdminDeleteDailyMessageCommentUseCase
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.dailymessage.exception.DailyMessageException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class AdminDeleteDailyMessageCommentUseCaseImpl(
    private val dailyMessageCommentRepository: DailyMessageCommentRepository
) : AdminDeleteDailyMessageCommentUseCase {

    @Transactional
    override fun execute(commentId: Long) {
        val comment = dailyMessageCommentRepository.findById(DailyMessageCommentId.of(commentId))
            ?: throw DailyMessageException.dailyMessageCommentNotFound()
        log.info(
            "admin delete daily message comment id={}, dailyMessageId={}, memberId={}",
            commentId,
            comment.dailyMessageId.value,
            comment.memberId
        )
        CommentSubtree.levelsDeepestFirst(comment.id.value) { parentIds ->
            dailyMessageCommentRepository.findByParentCommentIds(parentIds).map { it.id.value }
        }.forEach { dailyMessageCommentRepository.deleteAllByIds(it) }
    }

    companion object {
        private val log = LoggerFactory.getLogger(AdminDeleteDailyMessageCommentUseCaseImpl::class.java)
    }
}
