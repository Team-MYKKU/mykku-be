package com.example.mykku.admin.dto.dailymessage

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.dailymessage.application.dto.DailyMessageVisibilityResult

data class DailyMessageVisibilityResponse(
    val id: Long,
    val visibility: ContentVisibility
) {
    companion object {
        fun from(result: DailyMessageVisibilityResult): DailyMessageVisibilityResponse =
            DailyMessageVisibilityResponse(id = result.id, visibility = result.visibility)
    }
}
