package com.example.mykku.feed.application.port.output

import com.example.mykku.feed.domain.entity.Feed

interface FeedBlockFilterPort {
    fun getHiddenMemberIds(viewerId: Long?): Set<Long>
    fun excludeBlockedFeeds(feeds: List<Feed>, viewerId: Long?): List<Feed>
    fun excludeBlockedFeeds(feeds: List<Feed>, viewerId: Long?, hiddenMemberIds: Set<Long>): List<Feed>
}
