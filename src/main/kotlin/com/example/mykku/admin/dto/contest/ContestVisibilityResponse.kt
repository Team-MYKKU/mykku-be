package com.example.mykku.admin.dto.contest

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.application.dto.ContestVisibilityResult

data class ContestVisibilityResponse(
    val id: Long,
    val visibility: ContentVisibility
) {
    companion object {
        fun from(result: ContestVisibilityResult): ContestVisibilityResponse =
            ContestVisibilityResponse(id = result.id, visibility = result.visibility)
    }
}
