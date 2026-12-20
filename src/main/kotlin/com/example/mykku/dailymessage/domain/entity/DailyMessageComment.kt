package com.example.mykku.dailymessage.domain.entity

import com.example.mykku.common.time.DomainClock
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import com.example.mykku.dailymessage.exception.DailyMessageException
import com.example.mykku.dailymessage.policy.DailyMessageLimits
import java.time.LocalDateTime

class DailyMessageComment private constructor(
    val id: DailyMessageCommentId,
    val dailyMessageId: DailyMessageId,
    val memberPk: Long?,
    val content: String,
    val likeCount: Int,
    val parentCommentId: DailyMessageCommentId?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {
    companion object {
        fun create(
            dailyMessageId: DailyMessageId,
            memberPk: Long,
            content: String,
            parentCommentId: DailyMessageCommentId? = null
        ): DailyMessageComment {
            validateContent(content)
            val now = DomainClock.now()
            return DailyMessageComment(
                id = DailyMessageCommentId(0L),
                dailyMessageId = dailyMessageId,
                memberPk = memberPk,
                content = content,
                likeCount = 0,
                parentCommentId = parentCommentId,
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: DailyMessageCommentId,
            dailyMessageId: DailyMessageId,
            memberPk: Long?,
            content: String,
            likeCount: Int,
            parentCommentId: DailyMessageCommentId?,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): DailyMessageComment {
            return DailyMessageComment(
                id = id,
                dailyMessageId = dailyMessageId,
                memberPk = memberPk,
                content = content,
                likeCount = likeCount,
                parentCommentId = parentCommentId,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }

        private fun validateContent(content: String) {
            if (content.length > DailyMessageLimits.COMMENT_CONTENT_MAX_LENGTH) {
                throw DailyMessageException.dailyMessageCommentContentTooLong()
            }
        }
    }

    fun updateContent(newContent: String): DailyMessageComment {
        validateContent(newContent)
        return DailyMessageComment(
            id = this.id,
            dailyMessageId = this.dailyMessageId,
            memberPk = this.memberPk,
            content = newContent,
            likeCount = this.likeCount,
            parentCommentId = this.parentCommentId,
            createdAt = this.createdAt,
            updatedAt = DomainClock.now()
        )
    }

    fun isOwnedBy(memberPk: Long): Boolean {
        return this.memberPk == memberPk
    }
}
