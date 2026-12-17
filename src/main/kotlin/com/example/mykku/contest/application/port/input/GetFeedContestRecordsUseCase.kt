package com.example.mykku.contest.application.port.input

import com.example.mykku.contest.application.dto.FeedContestRecordsResult

interface GetFeedContestRecordsUseCase {
    fun execute(feedId: Long): FeedContestRecordsResult
}
