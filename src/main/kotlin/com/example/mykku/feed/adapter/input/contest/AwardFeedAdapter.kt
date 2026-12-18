package com.example.mykku.feed.adapter.input.contest

import com.example.mykku.contest.application.port.output.AwardFeedPort
import com.example.mykku.feed.application.dto.GetFeedsByIdsQuery
import com.example.mykku.feed.application.dto.PagedFeedsResult
import com.example.mykku.feed.application.port.input.GetFeedsByIdsUseCase
import com.example.mykku.feed.domain.vo.FeedId
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Component

@Component
class AwardFeedAdapter(
    private val getFeedsByIdsUseCase: GetFeedsByIdsUseCase
) : AwardFeedPort {

    override fun findPagedFeeds(feedIds: List<Long>, viewerPk: Long, pageable: Pageable): PagedFeedsResult =
        getFeedsByIdsUseCase.execute(GetFeedsByIdsQuery(feedIds.map { FeedId.of(it) }, viewerPk, pageable))
}
