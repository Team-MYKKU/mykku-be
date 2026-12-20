package com.example.mykku.admin.dto.event

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.application.dto.ChangeEventVisibilityCommand
import jakarta.validation.constraints.NotNull

data class EventVisibilityChangeRequest(
    @field:NotNull(message = VISIBILITY_REQUIRED)
    val visibility: ContentVisibility?
) {
    fun toCommand(eventId: Long): ChangeEventVisibilityCommand = ChangeEventVisibilityCommand(eventId, visibility!!)

    companion object {
        const val VISIBILITY_REQUIRED = "공개 상태는 필수입니다"
    }
}
