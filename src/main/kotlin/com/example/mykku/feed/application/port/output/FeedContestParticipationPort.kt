package com.example.mykku.feed.application.port.output

interface FeedContestParticipationPort {
    fun recordParticipation(memberPk: Long, feedId: Long, feedTagTitles: List<String>)
    fun findRecordsByFeedId(feedId: Long): FeedContestRecords
    fun deleteRecords(records: FeedContestRecords)
}
