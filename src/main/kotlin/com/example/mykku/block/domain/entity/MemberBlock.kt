package com.example.mykku.block.domain.entity

import com.example.mykku.block.domain.vo.MemberBlockId
import com.example.mykku.block.exception.BlockException
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.time.DomainClock
import java.time.LocalDateTime

class MemberBlock private constructor(
    val id: MemberBlockId?,
    val blockerId: Long,
    val blockedId: Long,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {

    companion object {
        fun create(
            blockerId: Long,
            blockedId: Long
        ): MemberBlock {
            if (blockerId == blockedId) throw BlockException.cannotBlockSelf()
            val now = DomainClock.now()
            return MemberBlock(
                id = null,
                blockerId = blockerId,
                blockedId = blockedId,
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: MemberBlockId,
            blockerId: Long,
            blockedId: Long,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): MemberBlock {
            return MemberBlock(
                id = id,
                blockerId = blockerId,
                blockedId = blockedId,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }
    }

    fun requireId(): MemberBlockId = requirePersistedId(id, "MemberBlock")
}
