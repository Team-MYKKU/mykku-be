package com.example.mykku.board.application.port.input

import com.example.mykku.board.application.dto.BoardVisibilityResult
import com.example.mykku.board.application.dto.ChangeBoardVisibilityCommand

interface ChangeBoardVisibilityUseCase {
    fun execute(command: ChangeBoardVisibilityCommand): BoardVisibilityResult
}
