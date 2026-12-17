package com.example.mykku.feed.application.port.output

interface FeedContestTagPort {
    fun findContestTagTitles(titles: Collection<String>): Set<String>
}
