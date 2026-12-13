package com.example.mykku.feed.application.dto

sealed interface ExpectedPinnedFeed {

    fun allows(currentFeedId: Long?): Boolean

    data object Any : ExpectedPinnedFeed {
        override fun allows(currentFeedId: Long?): Boolean = true
    }

    data class Exactly(val feedId: Long?) : ExpectedPinnedFeed {
        override fun allows(currentFeedId: Long?): Boolean = feedId == currentFeedId
    }
}
