package com.example.mykku.like.domain.entity

import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.like.domain.vo.LikeBoardId
import java.time.LocalDateTime

class LikeBoardEntity private constructor(
    val id: LikeBoardId?,
    val memberPk: Long,
    val boardId: Long,
    val createdAt: LocalDateTime?,
    val updatedAt: LocalDateTime?
) {
    companion object {
        fun create(
            memberPk: Long,
            boardId: Long
        ): LikeBoardEntity {
            return LikeBoardEntity(
                id = null,
                memberPk = memberPk,
                boardId = boardId,
                createdAt = null,
                updatedAt = null
            )
        }

        fun reconstitute(
            id: Long,
            memberPk: Long,
            boardId: Long,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): LikeBoardEntity {
            return LikeBoardEntity(
                id = LikeBoardId.of(id),
                memberPk = memberPk,
                boardId = boardId,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }
    }

    fun requireId(): LikeBoardId = requirePersistedId(id, "LikeBoardEntity")
}
