package com.example.mykku.contest.application.port.input

import com.example.mykku.contest.application.dto.ContestWinnersListResult
import com.example.mykku.contest.application.dto.GetContestWinnersListQuery

interface GetContestWinnersListUseCase {
    fun execute(query: GetContestWinnersListQuery): ContestWinnersListResult
}
