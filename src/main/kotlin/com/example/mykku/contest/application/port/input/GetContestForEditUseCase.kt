package com.example.mykku.contest.application.port.input

import com.example.mykku.contest.application.dto.ContestEditResult
import com.example.mykku.contest.application.dto.GetContestForEditQuery

interface GetContestForEditUseCase {
    fun execute(query: GetContestForEditQuery): ContestEditResult
}
