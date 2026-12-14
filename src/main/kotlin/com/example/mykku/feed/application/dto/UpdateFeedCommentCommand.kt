package com.example.mykku.feed.application.dto

data class UpdateFeedCommentCommand(
    val commentId: Long,
    val content: String
)
