package com.example.mykku.like.application.dto

data class LikeFeedCommand(
    val memberPk: Long,
    val feedId: Long,
    val likerNickname: String?
)

data class UnlikeFeedCommand(
    val memberPk: Long,
    val feedId: Long
)
