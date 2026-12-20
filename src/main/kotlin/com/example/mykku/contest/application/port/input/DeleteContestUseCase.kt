package com.example.mykku.contest.application.port.input

import com.example.mykku.contest.application.dto.DeleteContestCommand

interface DeleteContestUseCase {
    fun execute(command: DeleteContestCommand)
}
