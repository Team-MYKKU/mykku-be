package com.example.mykku.contest.application.port.input

import com.example.mykku.contest.application.dto.DeleteFeedContestRecordsCommand

interface DeleteFeedContestRecordsUseCase {
    fun execute(command: DeleteFeedContestRecordsCommand)
}
