package com.example.mykku.feed.application.dto

import com.example.mykku.feed.domain.vo.FeedId
import org.springframework.data.domain.Pageable

data class GetFeedsByIdsQuery(
    val feedIds: List<FeedId>,
    val viewerId: Long,
    val pageable: Pageable
)
