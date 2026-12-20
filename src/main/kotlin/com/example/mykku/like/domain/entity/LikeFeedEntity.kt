package com.example.mykku.like.domain.entity

import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.like.domain.vo.LikeFeedId
import java.time.LocalDateTime

class LikeFeedEntity private constructor(
    val id: LikeFeedId?,
    val memberPk: Long,
    val feedId: Long,
    val createdAt: LocalDateTime?,
    val updatedAt: LocalDateTime?
) {
    companion object {
        fun create(
            memberPk: Long,
            feedId: Long
        ): LikeFeedEntity {
            return LikeFeedEntity(
                id = null,
                memberPk = memberPk,
                feedId = feedId,
                createdAt = null,
                updatedAt = null
            )
        }

        fun reconstitute(
            id: Long,
            memberPk: Long,
            feedId: Long,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): LikeFeedEntity {
            return LikeFeedEntity(
                id = LikeFeedId.of(id),
                memberPk = memberPk,
                feedId = feedId,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }
    }

    fun requireId(): LikeFeedId = requirePersistedId(id, "LikeFeedEntity")
}
