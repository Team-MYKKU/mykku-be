package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.domain.entity.DailyMessageComment
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.dailymessage.exception.DailyMessageException
import org.springframework.stereotype.Component

@Component
class DailyMessageCommentVisibility(
    private val dailyMessageCommentRepository: DailyMessageCommentRepository
) {

    fun findVisible(commentId: Long, scope: ViewerScope): DailyMessageComment {
        val id = DailyMessageCommentId.of(commentId)
        val comment = dailyMessageCommentRepository.findById(id)
            ?: throw DailyMessageException.dailyMessageCommentNotFound()
        val visibility = dailyMessageCommentRepository.findDailyMessageVisibilityByCommentId(id) ?: return comment
        if (!scope.canSee(visibility)) throw DailyMessageException.dailyMessageCommentNotFound()
        return comment
    }
}
