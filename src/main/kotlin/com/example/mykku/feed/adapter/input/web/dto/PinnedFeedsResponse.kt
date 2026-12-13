package com.example.mykku.feed.adapter.input.web.dto

import com.example.mykku.feed.application.dto.PinnedFeedsResult

data class PinnedFeedsResponse(
    val feeds: List<FeedResponse>
) {
    companion object {
        fun from(result: PinnedFeedsResult): PinnedFeedsResponse =
            PinnedFeedsResponse(feeds = result.feeds.map { FeedResponse.from(it) })
    }
}
