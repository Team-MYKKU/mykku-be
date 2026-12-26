package com.example.mykku.board.application.dto

import com.example.mykku.common.domain.vo.ContentVisibility

data class ChangeBoardVisibilityCommand(
    val boardId: Long,
    val visibility: ContentVisibility
)
