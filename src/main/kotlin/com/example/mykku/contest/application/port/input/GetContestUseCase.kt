package com.example.mykku.contest.application.port.input

import com.example.mykku.contest.application.dto.ContestDetailResult
import com.example.mykku.contest.application.dto.GetContestQuery

interface GetContestUseCase {
    fun execute(query: GetContestQuery): ContestDetailResult
}
