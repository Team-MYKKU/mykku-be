package com.example.mykku.admin.dto.fannote

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.fannote.application.dto.FanNoteVisibilityResult

data class FanNoteVisibilityResponse(
    val id: Long,
    val visibility: ContentVisibility
) {
    companion object {
        fun from(result: FanNoteVisibilityResult): FanNoteVisibilityResponse =
            FanNoteVisibilityResponse(id = result.id, visibility = result.visibility)
    }
}
