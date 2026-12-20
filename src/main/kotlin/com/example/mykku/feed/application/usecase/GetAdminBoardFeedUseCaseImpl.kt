package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardException
import com.example.mykku.feed.application.dto.AdminFeedAuthorResult
import com.example.mykku.feed.application.dto.AdminFeedCommentResult
import com.example.mykku.feed.application.dto.AdminFeedDetailResult
import com.example.mykku.feed.application.dto.AdminFeedImageResult
import com.example.mykku.feed.application.dto.AdminPinnedFeedResult
import com.example.mykku.feed.application.dto.GetAdminBoardFeedQuery
import com.example.mykku.feed.application.port.input.GetAdminBoardFeedUseCase
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.application.port.output.FeedTagRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetAdminBoardFeedUseCaseImpl(
    private val boardRepository: BoardRepository,
    private val feedRepository: FeedRepository,
    private val feedImageRepository: FeedImageRepository,
    private val feedTagRepository: FeedTagRepository,
    private val memberRepository: MemberRepository,
    private val likeFeedRepository: LikeFeedRepository,
    private val adminFeedCommentReader: AdminFeedCommentReader,
    private val pinnedFeedReader: PinnedFeedReader
) : GetAdminBoardFeedUseCase {

    override fun execute(query: GetAdminBoardFeedQuery): AdminFeedDetailResult {
        val board = boardRepository.findById(BoardId.of(query.boardId)) ?: throw BoardException.boardNotFound()
        val feed = feedRepository.findById(FeedId.of(query.feedId))
            ?.takeIf { it.boardId == query.boardId }
            ?: throw FeedException.feedNotFound()
        return toResult(board, feed, adminFeedCommentReader.read(feed.requireId()))
    }

    private fun toResult(board: Board, feed: Feed, comments: List<AdminFeedCommentResult>): AdminFeedDetailResult {
        val feedId = feed.requireId()
        return AdminFeedDetailResult(
            id = feedId.value,
            boardId = board.id.value,
            boardTitle = board.title,
            title = feed.title,
            content = feed.content,
            images = feedImageRepository.findByFeedId(feedId).sortedBy { it.id?.value }
                .map { AdminFeedImageResult(it.requireId().value, it.url) },
            tags = feedTagRepository.findByFeedId(feedId).map { it.title },
            author = AdminFeedAuthorResult.of(feed.memberPk?.let { memberRepository.findById(MemberPk.of(it)) }),
            authorPk = feed.memberPk,
            createdAt = feed.createdAt,
            likeCount = likeFeedRepository.countByFeedId(feedId.value),
            commentCount = comments.size,
            comments = comments,
            boardPinnedFeed = AdminPinnedFeedResult.of(pinnedFeedReader.read(board))
        )
    }
}
