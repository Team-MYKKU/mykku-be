package com.example.mykku.like.domain.entity

import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.like.domain.vo.LikeFeedCommentId
import java.time.LocalDateTime

class LikeFeedCommentEntity private constructor(
    val id: LikeFeedCommentId?,
    val memberPk: Long,
    val feedCommentId: Long,
    val createdAt: LocalDateTime?,
    val updatedAt: LocalDateTime?
) {
    companion object {
        fun create(
            memberPk: Long,
            feedCommentId: Long
        ): LikeFeedCommentEntity {
            return LikeFeedCommentEntity(
                id = null,
                memberPk = memberPk,
                feedCommentId = feedCommentId,
                createdAt = null,
                updatedAt = null
            )
        }

        fun reconstitute(
            id: Long,
            memberPk: Long,
            feedCommentId: Long,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): LikeFeedCommentEntity {
            return LikeFeedCommentEntity(
                id = LikeFeedCommentId.of(id),
                memberPk = memberPk,
                feedCommentId = feedCommentId,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }
    }

    fun requireId(): LikeFeedCommentId = requirePersistedId(id, "LikeFeedCommentEntity")
}
