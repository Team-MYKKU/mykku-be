package com.example.mykku.feed.domain.vo

import com.example.mykku.feed.exception.FeedException
import com.example.mykku.feed.policy.FeedLimits

@JvmInline
value class SearchKeyword private constructor(val value: String) {
    companion object {
        fun of(raw: String): SearchKeyword {
            val normalized = raw.trim().lowercase()
            if (normalized.isEmpty()) throw FeedException.searchKeywordEmpty()
            if (normalized.length > FeedLimits.SEARCH_KEYWORD_MAX_LENGTH) throw FeedException.searchKeywordTooLong()
            return SearchKeyword(normalized)
        }
    }
}
