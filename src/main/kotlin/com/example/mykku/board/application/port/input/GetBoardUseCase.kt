package com.example.mykku.board.application.port.input

import com.example.mykku.board.application.dto.BoardResult
import com.example.mykku.board.application.dto.GetBoardQuery

interface GetBoardUseCase {
    fun execute(query: GetBoardQuery): BoardResult
}
