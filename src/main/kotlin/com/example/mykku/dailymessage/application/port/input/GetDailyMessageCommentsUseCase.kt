package com.example.mykku.dailymessage.application.port.input

import com.example.mykku.comment.application.dto.CommentPageResult
import com.example.mykku.dailymessage.application.dto.GetDailyMessageCommentsQuery

interface GetDailyMessageCommentsUseCase {
    fun execute(query: GetDailyMessageCommentsQuery): CommentPageResult
}
