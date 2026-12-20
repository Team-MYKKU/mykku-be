package com.example.mykku.admin.dto.event

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.application.dto.EventVisibilityResult

data class EventVisibilityResponse(
    val id: Long,
    val visibility: ContentVisibility
) {
    companion object {
        fun from(result: EventVisibilityResult): EventVisibilityResponse =
            EventVisibilityResponse(id = result.id, visibility = result.visibility)
    }
}
