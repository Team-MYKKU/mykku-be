package com.example.mykku.contest.application.port.input

import com.example.mykku.contest.application.dto.ChangeContestVisibilityCommand
import com.example.mykku.contest.application.dto.ContestVisibilityResult

interface ChangeContestVisibilityUseCase {
    fun execute(command: ChangeContestVisibilityCommand): ContestVisibilityResult
}
