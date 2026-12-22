package com.example.mykku.admin.dto.board

import com.example.mykku.board.application.dto.ChangeBoardVisibilityCommand
import com.example.mykku.common.domain.vo.ContentVisibility
import jakarta.validation.constraints.NotNull

data class BoardVisibilityChangeRequest(
    @field:NotNull(message = VISIBILITY_REQUIRED)
    val visibility: ContentVisibility?
) {
    fun toCommand(boardId: Long): ChangeBoardVisibilityCommand = ChangeBoardVisibilityCommand(boardId, visibility!!)

    companion object {
        const val VISIBILITY_REQUIRED = "공개 상태는 필수입니다"
    }
}
