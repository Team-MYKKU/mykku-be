package com.example.mykku.dailymessage.application.dto

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.dailymessage.domain.entity.DailyMessage
import java.time.LocalDate
import java.time.LocalDateTime

data class DailyMessageResult(
    val id: Long,
    val title: String,
    val content: String,
    val date: LocalDate,
    val createdAt: LocalDateTime,
    val visibility: ContentVisibility
) {
    companion object {
        fun from(dailyMessage: DailyMessage): DailyMessageResult {
            return DailyMessageResult(
                id = dailyMessage.id.value,
                title = dailyMessage.title,
                content = dailyMessage.content,
                date = dailyMessage.date,
                createdAt = dailyMessage.createdAt,
                visibility = dailyMessage.visibility
            )
        }
    }
}

data class DailyMessageVisibilityResult(
    val id: Long,
    val visibility: ContentVisibility
)
