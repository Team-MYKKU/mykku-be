package com.example.mykku.board.application.dto

import com.example.mykku.common.domain.vo.ContentVisibility

data class CreateBoardCommand(
    val title: String,
    val logo: String,
    val visibility: ContentVisibility
)
