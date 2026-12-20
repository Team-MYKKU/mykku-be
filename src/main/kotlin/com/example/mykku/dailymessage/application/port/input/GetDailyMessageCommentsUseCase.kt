package com.example.mykku.dailymessage.application.port.input

import com.example.mykku.comment.application.dto.CommentPageResult
import org.springframework.data.domain.Pageable

interface GetDailyMessageCommentsUseCase {
    fun execute(dailyMessageId: Long, memberPk: Long?, pageable: Pageable): CommentPageResult
}
