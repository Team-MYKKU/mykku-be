package com.example.mykku.block.domain.entity

import com.example.mykku.block.domain.vo.BlockedKeyword
import com.example.mykku.block.domain.vo.KeywordBlockId
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.time.DomainClock
import java.time.LocalDateTime

class KeywordBlock private constructor(
    val id: KeywordBlockId?,
    val memberId: Long,
    val keyword: String,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {

    companion object {
        const val KEYWORD_MAX_LENGTH = BlockedKeyword.MAX_LENGTH
        const val MAX_KEYWORD_COUNT = 100

        fun create(
            memberId: Long,
            keyword: String
        ): KeywordBlock {
            val blockedKeyword = BlockedKeyword.of(keyword)
            val now = DomainClock.now()
            return KeywordBlock(
                id = null,
                memberId = memberId,
                keyword = blockedKeyword.value,
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: KeywordBlockId,
            memberId: Long,
            keyword: String,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): KeywordBlock {
            return KeywordBlock(
                id = id,
                memberId = memberId,
                keyword = keyword,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }
    }

    fun requireId(): KeywordBlockId = requirePersistedId(id, "KeywordBlock")
}
