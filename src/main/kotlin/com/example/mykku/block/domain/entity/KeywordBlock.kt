package com.example.mykku.block.domain.entity

import com.example.mykku.block.domain.vo.BlockedKeyword
import com.example.mykku.block.domain.vo.KeywordBlockId
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.time.DomainClock
import java.time.LocalDateTime

class KeywordBlock private constructor(
    val id: KeywordBlockId?,
    val memberPk: Long,
    val keyword: String,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {

    companion object {
        fun create(
            memberPk: Long,
            keyword: String
        ): KeywordBlock {
            val blockedKeyword = BlockedKeyword.of(keyword)
            val now = DomainClock.now()
            return KeywordBlock(
                id = null,
                memberPk = memberPk,
                keyword = blockedKeyword.value,
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: KeywordBlockId,
            memberPk: Long,
            keyword: String,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): KeywordBlock {
            return KeywordBlock(
                id = id,
                memberPk = memberPk,
                keyword = keyword,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }
    }

    fun requireId(): KeywordBlockId = requirePersistedId(id, "KeywordBlock")
}
