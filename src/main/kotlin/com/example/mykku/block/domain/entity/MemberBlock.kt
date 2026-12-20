package com.example.mykku.block.domain.entity

import com.example.mykku.block.domain.vo.MemberBlockId
import com.example.mykku.block.exception.BlockException
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.time.DomainClock
import java.time.LocalDateTime

class MemberBlock private constructor(
    val id: MemberBlockId?,
    val blockerPk: Long,
    val blockedPk: Long,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {

    companion object {
        fun create(
            blockerPk: Long,
            blockedPk: Long
        ): MemberBlock {
            if (blockerPk == blockedPk) throw BlockException.cannotBlockSelf()
            val now = DomainClock.now()
            return MemberBlock(
                id = null,
                blockerPk = blockerPk,
                blockedPk = blockedPk,
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: MemberBlockId,
            blockerPk: Long,
            blockedPk: Long,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): MemberBlock {
            return MemberBlock(
                id = id,
                blockerPk = blockerPk,
                blockedPk = blockedPk,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }
    }

    fun requireId(): MemberBlockId = requirePersistedId(id, "MemberBlock")
}
