package com.example.mykku.feed.adapter.output.persistence

interface AdminFeedCountRow {
    fun getFeedCount(): Long
    fun getMaxFeedId(): Long?
}
