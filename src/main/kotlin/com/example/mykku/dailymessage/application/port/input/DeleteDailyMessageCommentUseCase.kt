package com.example.mykku.dailymessage.application.port.input

interface DeleteDailyMessageCommentUseCase {
    fun execute(commentId: Long, memberPk: Long)
}
