package com.example.mykku.board.application.port.input

import com.example.mykku.board.application.dto.BoardResult
import com.example.mykku.board.application.dto.ReorderBoardsCommand

interface ReorderBoardsUseCase {
    fun execute(command: ReorderBoardsCommand): List<BoardResult>
}
