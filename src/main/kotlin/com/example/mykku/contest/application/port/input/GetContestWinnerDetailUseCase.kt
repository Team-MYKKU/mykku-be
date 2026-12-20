package com.example.mykku.contest.application.port.input

import com.example.mykku.contest.application.dto.ContestWinnerDetailResult
import com.example.mykku.contest.application.dto.GetContestWinnerDetailQuery

interface GetContestWinnerDetailUseCase {
    fun execute(query: GetContestWinnerDetailQuery): ContestWinnerDetailResult
}
