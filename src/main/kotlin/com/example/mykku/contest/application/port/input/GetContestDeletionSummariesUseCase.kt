package com.example.mykku.contest.application.port.input

import com.example.mykku.contest.application.dto.ContestDeletionSummaryResult
import com.example.mykku.contest.application.dto.GetContestDeletionSummariesQuery

interface GetContestDeletionSummariesUseCase {
    fun execute(query: GetContestDeletionSummariesQuery): Map<Long, ContestDeletionSummaryResult>
}
