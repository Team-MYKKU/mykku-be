package com.example.mykku.board.application.port.input

import com.example.mykku.board.application.dto.DeleteBoardCommand

interface DeleteBoardUseCase {
    fun execute(command: DeleteBoardCommand)
}
