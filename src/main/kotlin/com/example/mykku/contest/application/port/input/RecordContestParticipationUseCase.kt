package com.example.mykku.contest.application.port.input

import com.example.mykku.contest.application.dto.RecordContestParticipationCommand

interface RecordContestParticipationUseCase {
    fun execute(command: RecordContestParticipationCommand)
}
