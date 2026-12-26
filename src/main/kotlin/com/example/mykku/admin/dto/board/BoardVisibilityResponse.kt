package com.example.mykku.admin.dto.board

import com.example.mykku.board.application.dto.BoardVisibilityResult
import com.example.mykku.common.domain.vo.ContentVisibility

data class BoardVisibilityResponse(
    val id: Long,
    val visibility: ContentVisibility
) {
    companion object {
        fun from(result: BoardVisibilityResult): BoardVisibilityResponse =
            BoardVisibilityResponse(id = result.id, visibility = result.visibility)
    }
}
