package com.example.mykku.board.application.usecase

import com.example.mykku.board.application.dto.BoardVisibilityResult
import com.example.mykku.board.application.dto.ChangeBoardVisibilityCommand
import com.example.mykku.board.application.port.input.ChangeBoardVisibilityUseCase
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardException
import com.example.mykku.common.util.AfterCommit
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ChangeBoardVisibilityUseCaseImpl(
    private val boardRepository: BoardRepository
) : ChangeBoardVisibilityUseCase {

    @Transactional
    override fun execute(command: ChangeBoardVisibilityCommand): BoardVisibilityResult {
        val id = BoardId.of(command.boardId)
        if (!boardRepository.updateVisibility(id, command.visibility)) throw BoardException.boardNotFound()
        val board = boardRepository.findById(id) ?: throw BoardException.boardNotFound()
        AfterCommit.run { log.info(CHANGE_LOG, id.value, command.visibility) }
        return BoardVisibilityResult(id = board.id.value, visibility = board.visibility)
    }

    companion object {
        private val log = LoggerFactory.getLogger(ChangeBoardVisibilityUseCaseImpl::class.java)
        private const val CHANGE_LOG = "admin change board visibility boardId={} visibility={}"
    }
}
