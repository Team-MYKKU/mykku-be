package com.example.mykku.contest.application.port.output

import com.example.mykku.feed.application.dto.PagedFeedsResult
import org.springframework.data.domain.Pageable

interface AwardFeedPort {
    fun findPagedFeeds(feedIds: List<Long>, viewerPk: Long, pageable: Pageable): PagedFeedsResult
}
