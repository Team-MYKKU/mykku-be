package com.example.mykku.admin.dto.dailymessage

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.dailymessage.application.dto.ChangeDailyMessageVisibilityCommand
import jakarta.validation.constraints.NotNull

data class DailyMessageVisibilityChangeRequest(
    @field:NotNull(message = VISIBILITY_REQUIRED)
    val visibility: ContentVisibility?
) {
    fun toCommand(dailyMessageId: Long): ChangeDailyMessageVisibilityCommand =
        ChangeDailyMessageVisibilityCommand(dailyMessageId, visibility!!)

    companion object {
        const val VISIBILITY_REQUIRED = "공개 상태는 필수입니다"
    }
}
