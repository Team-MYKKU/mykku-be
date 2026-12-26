package com.example.mykku.board.application.dto

import com.example.mykku.board.domain.entity.Board
import com.example.mykku.common.domain.vo.ContentVisibility

data class BoardResult(
    val id: Long,
    val title: String,
    val logo: String,
    val visibility: ContentVisibility
) {
    companion object {
        fun from(board: Board): BoardResult = BoardResult(
            id = board.id.value,
            title = board.title,
            logo = board.logo,
            visibility = board.visibility
        )
    }
}
