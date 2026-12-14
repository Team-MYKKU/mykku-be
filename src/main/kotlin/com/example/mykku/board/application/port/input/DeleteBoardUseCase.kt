package com.example.mykku.board.application.port.input

import com.example.mykku.board.application.dto.BoardFeedDisposition
import com.example.mykku.board.application.dto.DeleteBoardCommand

interface DeleteBoardUseCase {
    fun validate(command: DeleteBoardCommand): BoardFeedDisposition
    fun execute(boardId: Long)
}
