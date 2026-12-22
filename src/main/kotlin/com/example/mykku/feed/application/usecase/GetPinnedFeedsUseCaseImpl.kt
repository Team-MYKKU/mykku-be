package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardException
import com.example.mykku.feed.application.dto.GetPinnedFeedsQuery
import com.example.mykku.feed.application.dto.PinnedFeedsResult
import com.example.mykku.feed.application.port.input.GetPinnedFeedsUseCase
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetPinnedFeedsUseCaseImpl(
    private val boardRepository: BoardRepository,
    private val pinnedFeedReader: PinnedFeedReader,
    private val feedResultAssembler: FeedResultAssembler
) : GetPinnedFeedsUseCase {

    override fun execute(query: GetPinnedFeedsQuery): PinnedFeedsResult {
        val scope = query.scope.requireViewer()
        val board = boardRepository.findById(BoardId.of(query.boardId)) ?: throw BoardException.boardNotFound()
        board.requireVisibleTo(scope)
        val pinned = listOfNotNull(pinnedFeedReader.read(board))
        return PinnedFeedsResult(feedResultAssembler.assemble(pinned, query.memberPk))
    }
}
