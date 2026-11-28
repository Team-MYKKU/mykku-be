package com.example.mykku.feed.adapter.output.persistence

import java.time.LocalDateTime

interface AdminFeedRow {
    fun getId(): Long
    fun getTitle(): String
    fun getCreatedAt(): LocalDateTime
    fun getAuthorPk(): Long?
    fun getAuthorNickname(): String?
    fun getLikeCount(): Long
    fun getCommentCount(): Long
    fun getImageCount(): Long
}
