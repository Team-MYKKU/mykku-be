package com.example.mykku.feed.application.dto

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.feed.domain.vo.FeedId
import org.springframework.data.domain.Pageable

data class GetFeedsByIdsQuery(
    val feedIds: List<FeedId>,
    val viewerPk: Long,
    val pageable: Pageable,
    val scope: ViewerScope
)
