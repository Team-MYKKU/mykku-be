package com.example.mykku.feed.application.port.output

import com.example.mykku.feed.domain.entity.Feed

interface FeedBlockFilterPort {
    fun getHiddenMemberIds(viewerPk: Long?): Set<Long>
    fun excludeBlockedFeeds(feeds: List<Feed>, viewerPk: Long?): List<Feed>
    fun excludeBlockedFeeds(feeds: List<Feed>, viewerPk: Long?, hiddenMemberPks: Set<Long>): List<Feed>
}
