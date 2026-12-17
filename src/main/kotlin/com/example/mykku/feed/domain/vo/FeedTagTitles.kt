package com.example.mykku.feed.domain.vo

import com.example.mykku.feed.exception.FeedException
import com.example.mykku.feed.policy.FeedLimits

@JvmInline
value class FeedTagTitles private constructor(val values: List<String>) {
    companion object {
        fun of(raw: List<String>): FeedTagTitles {
            val normalized = raw.asSequence().map { it.trim() }.filter { it.isNotBlank() }.distinct().toList()
            if (normalized.size > FeedLimits.TAG_MAX_COUNT) throw FeedException.feedTagLimitExceeded()
            return FeedTagTitles(normalized)
        }
    }
}
