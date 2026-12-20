package com.example.mykku.like.domain.entity

import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.like.domain.vo.LikeDailyMessageCommentId
import java.time.LocalDateTime

class LikeDailyMessageCommentEntity private constructor(
    val id: LikeDailyMessageCommentId?,
    val memberPk: Long,
    val dailyMessageCommentId: Long,
    val createdAt: LocalDateTime?,
    val updatedAt: LocalDateTime?
) {
    companion object {
        fun create(
            memberPk: Long,
            dailyMessageCommentId: Long
        ): LikeDailyMessageCommentEntity {
            return LikeDailyMessageCommentEntity(
                id = null,
                memberPk = memberPk,
                dailyMessageCommentId = dailyMessageCommentId,
                createdAt = null,
                updatedAt = null
            )
        }

        fun reconstitute(
            id: Long,
            memberPk: Long,
            dailyMessageCommentId: Long,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): LikeDailyMessageCommentEntity {
            return LikeDailyMessageCommentEntity(
                id = LikeDailyMessageCommentId.of(id),
                memberPk = memberPk,
                dailyMessageCommentId = dailyMessageCommentId,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }
    }

    fun requireId(): LikeDailyMessageCommentId = requirePersistedId(id, "LikeDailyMessageCommentEntity")
}
