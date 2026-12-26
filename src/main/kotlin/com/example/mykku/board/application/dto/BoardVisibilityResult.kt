package com.example.mykku.board.application.dto

import com.example.mykku.common.domain.vo.ContentVisibility

data class BoardVisibilityResult(
    val id: Long,
    val visibility: ContentVisibility
)
