package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardException
import com.example.mykku.feed.application.dto.AuthorResult
import com.example.mykku.feed.application.dto.FeedDetailResult
import com.example.mykku.feed.application.dto.FeedImageResult
import com.example.mykku.feed.application.dto.TagResult
import com.example.mykku.feed.application.port.output.FeedBlockFilterPort
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.port.output.FeedContestTagPort
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.entity.FeedImage
import com.example.mykku.feed.domain.entity.FeedTag
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.role.application.usecase.RepresentativeRoleReader
import org.springframework.stereotype.Component

@Component
class FeedDetailAssembler(
    private val boardRepository: BoardRepository,
    private val representativeRoleReader: RepresentativeRoleReader,
    private val feedContestTagPort: FeedContestTagPort,
    private val likeFeedRepository: LikeFeedRepository,
    private val feedCommentRepository: FeedCommentRepository,
    private val feedBlockFilterPort: FeedBlockFilterPort
) {

    fun assemble(
        feed: Feed,
        images: List<FeedImage>,
        tags: List<FeedTag>,
        viewerId: Long?,
        authorOf: () -> Member?
    ): FeedDetailResult = toResult(feed, images, tags, lookUp(feed, tags, viewerId, authorOf))

    private fun lookUp(feed: Feed, tags: List<FeedTag>, viewerId: Long?, authorOf: () -> Member?): Lookups {
        val feedId = feed.requireId()
        val boardTitle = findBoardTitle(feed.boardId)
        val author = authorOf()?.let(::toAuthorResult)
        val contestTagTitles = feedContestTagPort.findContestTagTitles(tags.map { it.title })
        val isLiked = viewerId?.let { likeFeedRepository.existsByMemberIdAndFeedId(it, feedId.value) } ?: false
        val likeCount = likeFeedRepository.countByFeedId(feedId.value)
        return Lookups(boardTitle, author, contestTagTitles, isLiked, likeCount, countVisibleComments(feedId, viewerId))
    }

    private fun findBoardTitle(boardId: Long): String =
        (boardRepository.findById(BoardId(boardId)) ?: throw BoardException.boardNotFound()).title

    private fun toAuthorResult(member: Member): AuthorResult = AuthorResult(
        memberId = member.memberId,
        nickname = member.nickname,
        profileImage = member.profileImage,
        role = representativeRoleReader.read(member.roleId)
    )

    private fun countVisibleComments(feedId: FeedId, viewerId: Long?): Int =
        feedCommentRepository.countByFeedId(feedId, feedBlockFilterPort.getHiddenMemberIds(viewerId)).toInt()

    private fun toResult(feed: Feed, images: List<FeedImage>, tags: List<FeedTag>, lookups: Lookups) = FeedDetailResult(
        id = feed.requireId().value,
        author = lookups.author,
        boardId = feed.boardId,
        boardTitle = lookups.boardTitle,
        createdAt = feed.createdAt,
        updatedAt = feed.updatedAt,
        title = feed.title,
        content = feed.content,
        images = images.map { FeedImageResult(it.requireId().value, it.url, it.width, it.height) },
        tags = tags.map { TagResult(it.title, lookups.contestTagTitles.contains(it.title)) },
        likeCount = lookups.likeCount,
        isLiked = lookups.isLiked,
        commentCount = lookups.commentCount
    )

    private class Lookups(
        val boardTitle: String,
        val author: AuthorResult?,
        val contestTagTitles: Set<String>,
        val isLiked: Boolean,
        val likeCount: Int,
        val commentCount: Int
    )
}
