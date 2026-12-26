package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.application.dto.CreateDailyMessageCommentCommand
import com.example.mykku.dailymessage.application.dto.UpdateDailyMessageCommentCommand

data class CreateDailyMessageCommentRequest(
    val content: String,
    val parentCommentId: Long? = null
) {
    fun toCommand(
        dailyMessageId: Long,
        memberPk: Long,
        scope: ViewerScope
    ): CreateDailyMessageCommentCommand {
        return CreateDailyMessageCommentCommand(
            dailyMessageId = dailyMessageId,
            memberPk = memberPk,
            content = content,
            parentCommentId = parentCommentId,
            scope = scope
        )
    }
}

data class UpdateDailyMessageCommentRequest(
    val content: String
) {
    fun toCommand(commentId: Long, memberPk: Long, scope: ViewerScope): UpdateDailyMessageCommentCommand {
        return UpdateDailyMessageCommentCommand(
            commentId = commentId,
            memberPk = memberPk,
            content = content,
            scope = scope
        )
    }
}
