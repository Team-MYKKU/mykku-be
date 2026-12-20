package com.example.mykku.feed.application.port.output

data class FeedContestRecords(
    val participationIds: List<Long>,
    val winnerIds: List<Long>
)
