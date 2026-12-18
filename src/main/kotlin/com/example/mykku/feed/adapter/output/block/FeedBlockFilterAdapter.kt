package com.example.mykku.feed.adapter.output.block

import com.example.mykku.block.application.port.input.BlockFilterUseCase
import com.example.mykku.feed.application.port.output.FeedBlockFilterPort
import com.example.mykku.feed.domain.entity.Feed
import org.springframework.stereotype.Component

@Component
class FeedBlockFilterAdapter(
    private val blockFilterUseCase: BlockFilterUseCase
) : FeedBlockFilterPort {

    override fun getHiddenMemberIds(viewerPk: Long?): Set<Long> =
        blockFilterUseCase.getHiddenMemberIds(viewerPk)

    override fun excludeBlockedFeeds(feeds: List<Feed>, viewerPk: Long?): List<Feed> =
        blockFilterUseCase.filterContent(
            items = feeds,
            memberPk = viewerPk,
            memberPkExtractor = { it.memberPk },
            contentExtractors = FEED_TEXTS
        )

    override fun excludeBlockedFeeds(feeds: List<Feed>, viewerPk: Long?, hiddenMemberPks: Set<Long>): List<Feed> =
        blockFilterUseCase.filterContent(
            items = feeds,
            memberPk = viewerPk,
            hiddenMemberPks = hiddenMemberPks,
            memberPkExtractor = { it.memberPk },
            contentExtractors = FEED_TEXTS
        )

    private companion object {
        val FEED_TEXTS: List<(Feed) -> String?> = listOf({ it.title }, { it.content })
    }
}
