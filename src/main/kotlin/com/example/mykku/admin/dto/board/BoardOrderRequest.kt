package com.example.mykku.admin.dto.board

import com.example.mykku.board.application.dto.ReorderBoardsCommand
import com.fasterxml.jackson.annotation.JsonIgnore
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.NotNull

data class BoardOrderRequest(
    @field:NotNull(message = BOARD_IDS_REQUIRED_MESSAGE)
    val boardIds: List<Long?>? = null
) {
    @get:JsonIgnore
    @get:AssertTrue(message = BOARD_IDS_NULL_MESSAGE)
    val isBoardIdsWithoutNull: Boolean
        get() = boardIds.orEmpty().none { it == null }

    fun toCommand(): ReorderBoardsCommand = ReorderBoardsCommand(boardIds.orEmpty().filterNotNull())

    companion object {
        const val BOARD_IDS_REQUIRED_MESSAGE = "boardIds는 필수입니다"
        const val BOARD_IDS_NULL_MESSAGE = "boardIds에 빈 값(null)이 있습니다"
    }
}
