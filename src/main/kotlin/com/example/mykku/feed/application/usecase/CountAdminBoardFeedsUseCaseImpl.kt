package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardException
import com.example.mykku.feed.application.dto.AdminBoardFeedCountResult
import com.example.mykku.feed.application.port.input.CountAdminBoardFeedsUseCase
import com.example.mykku.feed.application.port.output.AdminFeedQueryRepository
import com.example.mykku.feed.domain.vo.BoardFeedFilter
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class CountAdminBoardFeedsUseCaseImpl(
    private val boardRepository: BoardRepository,
    private val adminFeedQueryRepository: AdminFeedQueryRepository
) : CountAdminBoardFeedsUseCase {

    override fun execute(boardId: Long, filter: BoardFeedFilter): AdminBoardFeedCountResult {
        if (!boardRepository.existsById(BoardId.of(boardId))) throw BoardException.boardNotFound()
        return adminFeedQueryRepository.countWithMaxId(boardId, filter)
    }
}
