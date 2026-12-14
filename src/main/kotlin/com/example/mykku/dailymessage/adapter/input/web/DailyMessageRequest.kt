package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.dailymessage.application.dto.CreateDailyMessageCommentCommand
import com.example.mykku.dailymessage.application.dto.UpdateDailyMessageCommentCommand

data class CreateDailyMessageCommentRequest(
    val content: String,
    val parentCommentId: Long? = null
) {
    fun toCommand(
        dailyMessageId: Long,
        memberId: Long
    ): CreateDailyMessageCommentCommand {
        return CreateDailyMessageCommentCommand(
            dailyMessageId = dailyMessageId,
            memberId = memberId,
            content = content,
            parentCommentId = parentCommentId
        )
    }
}

data class UpdateDailyMessageCommentRequest(
    val content: String
) {
    fun toCommand(commentId: Long, memberId: Long): UpdateDailyMessageCommentCommand {
        return UpdateDailyMessageCommentCommand(
            commentId = commentId,
            memberId = memberId,
            content = content
        )
    }
}
