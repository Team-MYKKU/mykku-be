package com.example.mykku.board.application.port.input

import com.example.mykku.board.application.dto.BoardResult
import com.example.mykku.board.application.dto.ListBoardsQuery

interface ListBoardsUseCase {
    fun execute(query: ListBoardsQuery): List<BoardResult>
}
