package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardException
import com.example.mykku.feed.application.dto.AdminFeedEditBoard
import com.example.mykku.feed.application.dto.AdminFeedEditResult
import com.example.mykku.feed.application.dto.AdminFeedImageResult
import com.example.mykku.feed.application.dto.GetAdminBoardFeedQuery
import com.example.mykku.feed.application.port.input.GetAdminFeedEditFormUseCase
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.application.port.output.FeedTagRepository
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetAdminFeedEditFormUseCaseImpl(
    private val boardRepository: BoardRepository,
    private val feedRepository: FeedRepository,
    private val feedImageRepository: FeedImageRepository,
    private val feedTagRepository: FeedTagRepository
) : GetAdminFeedEditFormUseCase {

    override fun execute(query: GetAdminBoardFeedQuery): AdminFeedEditResult {
        val board = boardRepository.findById(BoardId.of(query.boardId)) ?: throw BoardException.boardNotFound()
        val feed = feedRepository.findById(FeedId.of(query.feedId))
            ?.takeIf { it.boardId == query.boardId }
            ?: throw FeedException.feedNotFound()
        val feedId = feed.requireId()
        return AdminFeedEditResult(
            id = feedId.value,
            board = AdminFeedEditBoard(board.id.value, board.title),
            title = feed.title,
            content = feed.content,
            tags = feedTagRepository.findByFeedId(feedId).map { it.title },
            images = feedImageRepository.findByFeedId(feedId).sortedBy { it.id?.value }
                .map { AdminFeedImageResult(it.requireId().value, it.url) },
            authorPk = feed.memberId
        )
    }
}
