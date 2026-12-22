package com.example.mykku.feed.domain.entity

import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.time.DomainClock
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.feed.policy.FeedLimits
import java.time.LocalDateTime

class Feed private constructor(
    val id: FeedId?,
    val title: String,
    val content: String,
    val likeCount: Int,
    val commentCount: Int,
    val boardId: Long,
    val memberPk: Long?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {
    companion object {
        fun create(
            title: String,
            content: String,
            boardId: Long,
            memberPk: Long
        ): Feed {
            validateContent(content)
            val now = DomainClock.now()
            return Feed(
                id = null,
                title = title,
                content = content,
                likeCount = 0,
                commentCount = 0,
                boardId = boardId,
                memberPk = memberPk,
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: Long,
            title: String,
            content: String,
            likeCount: Int,
            commentCount: Int,
            boardId: Long,
            memberPk: Long?,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): Feed {
            return Feed(
                id = FeedId.of(id),
                title = title,
                content = content,
                likeCount = likeCount,
                commentCount = commentCount,
                boardId = boardId,
                memberPk = memberPk,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }

        fun validateUpdatedContent(content: String?) {
            content?.let { validateContent(it) }
        }

        private fun validateContent(content: String) {
            if (content.length > FeedLimits.CONTENT_MAX_LENGTH) {
                throw FeedException.feedContentTooLong()
            }
        }
    }

    fun update(
        title: String? = null,
        content: String? = null
    ): Feed {
        validateUpdatedContent(content)
        val newContent = content ?: this.content
        return Feed(
            id = this.id,
            title = title ?: this.title,
            content = newContent,
            likeCount = this.likeCount,
            commentCount = this.commentCount,
            boardId = this.boardId,
            memberPk = this.memberPk,
            createdAt = this.createdAt,
            updatedAt = DomainClock.now()
        )
    }

    fun isOwnedBy(memberPk: Long): Boolean = this.memberPk == memberPk

    fun requireId(): FeedId = requirePersistedId(id, "Feed")
}
