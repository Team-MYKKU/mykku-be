package com.example.mykku.feed.domain.entity

import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.time.DomainClock
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.feed.policy.FeedLimits
import java.time.LocalDateTime

class FeedComment private constructor(
    val id: FeedCommentId?,
    val content: String,
    val likeCount: Int,
    val feedId: FeedId,
    val parentCommentId: FeedCommentId?,
    val memberPk: Long?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {
    companion object {
        fun create(
            content: String,
            feedId: FeedId,
            memberPk: Long,
            parentCommentId: FeedCommentId? = null
        ): FeedComment {
            validateContent(content)
            val now = DomainClock.now()
            return FeedComment(
                id = null,
                content = content,
                likeCount = 0,
                feedId = feedId,
                parentCommentId = parentCommentId,
                memberPk = memberPk,
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: Long,
            content: String,
            likeCount: Int,
            feedId: Long,
            parentCommentId: Long?,
            memberPk: Long?,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): FeedComment {
            return FeedComment(
                id = FeedCommentId.of(id),
                content = content,
                likeCount = likeCount,
                feedId = FeedId.of(feedId),
                parentCommentId = parentCommentId?.let { FeedCommentId.of(it) },
                memberPk = memberPk,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }

        private fun validateContent(content: String) {
            if (content.length > FeedLimits.COMMENT_CONTENT_MAX_LENGTH) {
                throw FeedException.feedCommentContentTooLong()
            }
        }
    }

    fun updateContent(newContent: String): FeedComment {
        validateContent(newContent)
        return FeedComment(
            id = this.id,
            content = newContent,
            likeCount = this.likeCount,
            feedId = this.feedId,
            parentCommentId = this.parentCommentId,
            memberPk = this.memberPk,
            createdAt = this.createdAt,
            updatedAt = DomainClock.now()
        )
    }

    fun isOwnedBy(memberPk: Long): Boolean = this.memberPk == memberPk

    fun requireId(): FeedCommentId = requirePersistedId(id, "FeedComment")
}
