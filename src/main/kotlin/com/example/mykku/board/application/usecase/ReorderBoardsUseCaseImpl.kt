package com.example.mykku.board.application.usecase

import com.example.mykku.board.application.dto.BoardResult
import com.example.mykku.board.application.dto.ReorderBoardsCommand
import com.example.mykku.board.application.port.input.ReorderBoardsUseCase
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardOrder
import com.example.mykku.common.util.AfterCommit
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ReorderBoardsUseCaseImpl(
    private val boardRepository: BoardRepository
) : ReorderBoardsUseCase {

    @Transactional
    override fun execute(command: ReorderBoardsCommand): List<BoardResult> {
        val boards = boardRepository.findAll()
        val order = BoardOrder.of(command.boardIds, boards.map { it.id.value })
        boards.forEach { board ->
            board.placeAt(order.positionOf(board.id))
            boardRepository.save(board)
        }
        AfterCommit.run { log.info("admin reorder boards boardIds={}", command.boardIds) }
        return boardRepository.findAll().map { BoardResult.from(it) }
    }

    companion object {
        private val log = LoggerFactory.getLogger(ReorderBoardsUseCaseImpl::class.java)
    }
}
