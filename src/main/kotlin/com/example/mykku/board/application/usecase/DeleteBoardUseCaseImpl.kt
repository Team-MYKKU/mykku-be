package com.example.mykku.board.application.usecase

import com.example.mykku.board.application.dto.BoardFeedDisposition
import com.example.mykku.board.application.dto.DeleteBoardCommand
import com.example.mykku.board.application.port.input.DeleteBoardUseCase
import com.example.mykku.board.application.port.output.BoardFeedPort
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardFeedAction
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardException
import com.example.mykku.image.ImageCleanupPort
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class DeleteBoardUseCaseImpl(
    private val boardRepository: BoardRepository,
    private val boardFeedPort: BoardFeedPort,
    private val imageCleanupPort: ImageCleanupPort
) : DeleteBoardUseCase {

    @Transactional
    override fun execute(command: DeleteBoardCommand) {
        val feedCount = boardFeedPort.countByBoardId(command.boardId)
        when (val disposition = dispositionOf(command, feedCount)) {
            BoardFeedDisposition.None -> Unit
            BoardFeedDisposition.Delete -> boardFeedPort.deleteFeeds(command.boardId)
            is BoardFeedDisposition.Move -> boardFeedPort.moveFeeds(command.boardId, disposition.targetBoardId)
        }
        deleteBoard(command.boardId)
    }

    private fun dispositionOf(command: DeleteBoardCommand, feedCount: Int): BoardFeedDisposition {
        findBoard(command.boardId)
        if (feedCount == 0) return BoardFeedDisposition.None
        return when (command.feedAction) {
            null -> throw BoardException.boardHasFeeds()
            BoardFeedAction.MOVE ->
                BoardFeedDisposition.Move(validateMoveTarget(command.boardId, command.targetBoardId))
            BoardFeedAction.DELETE -> BoardFeedDisposition.Delete
        }
    }

    private fun deleteBoard(boardId: Long) {
        val board = findBoard(boardId)
        log.info("admin delete board id={}, title={}, logo={}", boardId, board.title, board.logo)
        boardRepository.delete(board)
        imageCleanupPort.deleteAfterCommit(listOf(board.logo))
    }

    private fun findBoard(boardId: Long): Board {
        return boardRepository.findById(BoardId.of(boardId))
            ?: throw BoardException.boardNotFound()
    }

    private fun validateMoveTarget(boardId: Long, targetBoardId: Long?): Long {
        if (targetBoardId == null) throw BoardException.moveTargetBoardNotFound()
        if (targetBoardId == boardId) throw BoardException.moveTargetSameBoard()
        if (!boardRepository.existsById(BoardId.of(targetBoardId))) throw BoardException.moveTargetBoardNotFound()
        return targetBoardId
    }

    companion object {
        private val log = LoggerFactory.getLogger(DeleteBoardUseCaseImpl::class.java)
    }
}
