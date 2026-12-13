package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardException
import com.example.mykku.feed.application.dto.AdminBoardFeedPageResult
import com.example.mykku.feed.application.dto.ListAdminBoardFeedsQuery
import com.example.mykku.feed.application.port.input.ListAdminBoardFeedsUseCase
import com.example.mykku.feed.application.port.output.AdminFeedQueryRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class ListAdminBoardFeedsUseCaseImpl(
    private val boardRepository: BoardRepository,
    private val adminFeedQueryRepository: AdminFeedQueryRepository,
    private val pinnedFeedReader: PinnedFeedReader
) : ListAdminBoardFeedsUseCase {

    override fun execute(query: ListAdminBoardFeedsQuery): AdminBoardFeedPageResult {
        val board = boardRepository.findById(BoardId.of(query.boardId)) ?: throw BoardException.boardNotFound()
        val page = adminFeedQueryRepository.findPage(query.boardId, query.filter, query.pageable)
        return AdminBoardFeedPageResult.of(board, page, pinnedFeedReader.read(board))
    }
}
