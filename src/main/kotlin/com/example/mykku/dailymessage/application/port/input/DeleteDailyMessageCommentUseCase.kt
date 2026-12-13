package com.example.mykku.dailymessage.application.port.input

interface DeleteDailyMessageCommentUseCase {
    fun execute(commentId: Long, memberId: Long)
}
