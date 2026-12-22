package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.feed.application.dto.GetMyFeedsQuery
import com.example.mykku.feed.application.dto.PagedFeedsResult
import com.example.mykku.feed.application.port.input.GetMyFeedsUseCase
import com.example.mykku.feed.application.port.output.FeedRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetMyFeedsUseCaseImpl(
    private val feedRepository: FeedRepository,
    private val boardRepository: BoardRepository,
    private val feedResultAssembler: FeedResultAssembler
) : GetMyFeedsUseCase {

    override fun execute(query: GetMyFeedsQuery): PagedFeedsResult {
        val hiddenBoardIds = boardRepository.findIdsHiddenFrom(query.scope.requireViewer().visibilities)
        val feedPage = feedRepository.findByMemberPkExcludingBoards(query.memberPk, hiddenBoardIds, query.pageable)

        return PagedFeedsResult(
            feeds = feedResultAssembler.assemble(feedPage.content, query.memberPk),
            currentPage = feedPage.number,
            totalPages = feedPage.totalPages,
            totalElements = feedPage.totalElements,
            size = feedPage.size,
            hasNext = feedPage.hasNext(),
            hasPrevious = feedPage.hasPrevious()
        )
    }
}
