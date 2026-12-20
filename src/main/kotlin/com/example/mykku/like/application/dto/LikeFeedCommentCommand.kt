package com.example.mykku.like.application.dto

data class LikeFeedCommentCommand(
    val memberPk: Long,
    val feedCommentId: Long
)

data class UnlikeFeedCommentCommand(
    val memberPk: Long,
    val feedCommentId: Long
)
