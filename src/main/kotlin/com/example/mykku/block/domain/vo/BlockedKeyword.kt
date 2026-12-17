package com.example.mykku.block.domain.vo

import com.example.mykku.block.exception.BlockException
import com.example.mykku.block.policy.BlockLimits

@JvmInline
value class BlockedKeyword private constructor(val value: String) {
    companion object {
        fun of(raw: String): BlockedKeyword {
            val normalized = normalize(raw)
            if (normalized.isBlank()) throw BlockException.keywordEmpty()
            if (normalized.length > BlockLimits.KEYWORD_MAX_LENGTH) throw BlockException.keywordTooLong()
            return BlockedKeyword(normalized)
        }

        fun normalize(raw: String): String = raw.trim().lowercase()
    }
}
