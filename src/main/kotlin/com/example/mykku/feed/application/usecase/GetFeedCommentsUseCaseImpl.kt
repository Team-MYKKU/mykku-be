package com.example.mykku.feed.application.usecase

import com.example.mykku.comment.application.dto.CommentPageResult
import com.example.mykku.feed.application.dto.GetFeedCommentsQuery
import com.example.mykku.feed.application.port.input.GetFeedCommentsUseCase
import com.example.mykku.feed.application.port.output.FeedBlockFilterPort
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.vo.FeedId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetFeedCommentsUseCaseImpl(
    private val feedRepository: FeedRepository,
    private val feedCommentRepository: FeedCommentRepository,
    private val feedCommentResultReader: FeedCommentResultReader,
    private val feedBlockFilterPort: FeedBlockFilterPort,
    private val feedVisibilityGuard: FeedVisibilityGuard
) : GetFeedCommentsUseCase {

    override fun execute(query: GetFeedCommentsQuery): CommentPageResult {
        val scope = query.scope.requireViewer()
        val feed = feedRepository.findByIdOrThrow(FeedId.of(query.feedId))
        val hiddenBoardIds = feedVisibilityGuard.requireNotOnHiddenBoard(feed, scope)
        val hiddenMemberPks = feedBlockFilterPort.getHiddenMemberIds(query.memberPk)
        val page = feedCommentRepository
            .findByFeedIdAndParentCommentIsNull(feed.requireId(), hiddenMemberPks, query.pageable)
        val comments = feedCommentResultReader.readAll(page.content, query.memberPk, hiddenMemberPks, hiddenBoardIds)
        return CommentPageResult.of(page, comments)
    }
}
