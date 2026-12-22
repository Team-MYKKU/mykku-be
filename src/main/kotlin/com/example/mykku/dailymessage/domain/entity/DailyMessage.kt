package com.example.mykku.dailymessage.domain.entity

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.time.DomainClock
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import com.example.mykku.dailymessage.exception.DailyMessageException
import com.example.mykku.dailymessage.policy.DailyMessageLimits
import java.time.LocalDate
import java.time.LocalDateTime

class DailyMessage private constructor(
    val id: DailyMessageId,
    val title: String,
    val content: String,
    val date: LocalDate,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
    val visibility: ContentVisibility
) {
    companion object {
        fun create(
            title: String,
            content: String,
            date: LocalDate,
            visibility: ContentVisibility
        ): DailyMessage {
            validateContent(content)
            val now = DomainClock.now()
            return DailyMessage(
                id = DailyMessageId(0L),
                title = title,
                content = content,
                date = date,
                createdAt = now,
                updatedAt = now,
                visibility = visibility
            )
        }

        fun reconstitute(
            id: DailyMessageId,
            title: String,
            content: String,
            date: LocalDate,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime,
            visibility: ContentVisibility
        ): DailyMessage {
            return DailyMessage(
                id = id,
                title = title,
                content = content,
                date = date,
                createdAt = createdAt,
                updatedAt = updatedAt,
                visibility = visibility
            )
        }

        private fun validateContent(content: String) {
            if (content.length > DailyMessageLimits.CONTENT_MAX_LENGTH) {
                throw DailyMessageException.dailyMessageContentTooLong()
            }
        }
    }

    fun requireVisibleTo(scope: ViewerScope) {
        if (!scope.canSee(visibility)) throw DailyMessageException.dailyMessageNotFound()
    }

    fun update(title: String, content: String, date: LocalDate): DailyMessage {
        validateContent(content)
        return DailyMessage(
            id = this.id,
            title = title,
            content = content,
            date = date,
            createdAt = this.createdAt,
            updatedAt = DomainClock.now(),
            visibility = this.visibility
        )
    }
}
