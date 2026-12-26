package com.example.mykku.feed.application.port.output

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope

interface FeedContestParticipationPort {
    fun recordParticipation(
        memberPk: Long,
        feedId: Long,
        feedTagTitles: List<String>,
        authorScope: ViewerScope,
        boardVisibility: ContentVisibility
    )
    fun findRecordsByFeedId(feedId: Long): FeedContestRecords
    fun deleteRecords(records: FeedContestRecords)
}
