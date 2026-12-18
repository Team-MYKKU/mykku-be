package com.example.mykku.contest.application.port.input

import com.example.mykku.contest.application.dto.ContestWinnerAnnouncementResult
import com.example.mykku.contest.application.dto.GetContestWinnerAnnouncementQuery

interface GetContestWinnerAnnouncementUseCase {
    fun execute(query: GetContestWinnerAnnouncementQuery): ContestWinnerAnnouncementResult
}
