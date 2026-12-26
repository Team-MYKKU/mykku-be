package com.example.mykku.admin.dto.fannote

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.fannote.application.dto.ChangeFanNoteVisibilityCommand
import jakarta.validation.constraints.NotNull

data class FanNoteVisibilityChangeRequest(
    @field:NotNull(message = VISIBILITY_REQUIRED)
    val visibility: ContentVisibility?
) {
    fun toCommand(fanNoteId: Long): ChangeFanNoteVisibilityCommand =
        ChangeFanNoteVisibilityCommand(fanNoteId, visibility!!)

    companion object {
        const val VISIBILITY_REQUIRED = "공개 상태는 필수입니다"
    }
}
