package com.example.mykku.dailymessage.application.port.input

import com.example.mykku.comment.application.dto.CommentResult
import com.example.mykku.dailymessage.application.dto.CreateDailyMessageCommentCommand

interface CreateDailyMessageCommentUseCase {
    fun execute(command: CreateDailyMessageCommentCommand): CommentResult
}
