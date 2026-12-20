package com.example.mykku.like.application.dto

import org.springframework.data.domain.Pageable

data class LikeBoardCommand(
    val memberPk: Long,
    val boardId: Long
)

data class UnlikeBoardCommand(
    val memberPk: Long,
    val boardId: Long
)

data class GetLikedBoardsQuery(
    val memberPk: Long,
    val pageable: Pageable
)
