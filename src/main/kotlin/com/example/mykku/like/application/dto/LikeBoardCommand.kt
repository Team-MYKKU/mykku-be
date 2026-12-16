package com.example.mykku.like.application.dto

import org.springframework.data.domain.Pageable

data class LikeBoardCommand(
    val memberId: Long,
    val boardId: Long
)

data class UnlikeBoardCommand(
    val memberId: Long,
    val boardId: Long
)

data class GetLikedBoardsQuery(
    val memberId: Long,
    val pageable: Pageable
)
