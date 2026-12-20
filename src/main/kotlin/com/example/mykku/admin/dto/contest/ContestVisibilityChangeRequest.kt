package com.example.mykku.admin.dto.contest

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.application.dto.ChangeContestVisibilityCommand
import jakarta.validation.constraints.NotNull

data class ContestVisibilityChangeRequest(
    @field:NotNull(message = VISIBILITY_REQUIRED)
    val visibility: ContentVisibility?
) {
    fun toCommand(contestId: Long): ChangeContestVisibilityCommand =
        ChangeContestVisibilityCommand(contestId, visibility!!)

    companion object {
        const val VISIBILITY_REQUIRED = "공개 상태는 필수입니다"
    }
}
