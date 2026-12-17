package com.example.mykku.feed.application.port.output

interface FeedContestParticipationPort {
    fun recordParticipation(memberId: Long, feedId: Long, feedTagTitles: List<String>)
    fun deleteRecordsByFeedId(feedId: Long)
}
