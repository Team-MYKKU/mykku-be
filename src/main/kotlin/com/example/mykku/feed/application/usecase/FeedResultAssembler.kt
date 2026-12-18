package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.feed.application.dto.AuthorResult
import com.example.mykku.feed.application.dto.CommentPreviewResult
import com.example.mykku.feed.application.dto.FeedImageResult
import com.example.mykku.feed.application.dto.FeedResult
import com.example.mykku.feed.application.dto.TagResult
import com.example.mykku.feed.application.port.output.FeedBlockFilterPort
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.port.output.FeedContestTagPort
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedTagRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.entity.FeedComment
import com.example.mykku.feed.domain.entity.FeedImage
import com.example.mykku.feed.domain.entity.FeedTag
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.member.application.usecase.MemberRoleReader
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.role.application.dto.RoleResult
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

@Component
class FeedResultAssembler(
    private val feedImageRepository: FeedImageRepository,
    private val feedTagRepository: FeedTagRepository,
    private val feedCommentRepository: FeedCommentRepository,
    private val boardRepository: BoardRepository,
    private val memberRoleReader: MemberRoleReader,
    private val feedContestTagPort: FeedContestTagPort,
    private val likeFeedRepository: LikeFeedRepository,
    private val feedBlockFilterPort: FeedBlockFilterPort
) {

    fun assemble(feeds: List<Feed>, viewerId: Long?): List<FeedResult> =
        assembleHiding(feeds, viewerId) { feedBlockFilterPort.getHiddenMemberIds(viewerId) }

    fun assemble(feeds: List<Feed>, viewerId: Long?, hiddenMemberIds: Set<Long>): List<FeedResult> =
        assembleHiding(feeds, viewerId) { hiddenMemberIds }

    private fun assembleHiding(
        feeds: List<Feed>,
        viewerId: Long?,
        hiddenMemberIdsOf: () -> Set<Long>
    ): List<FeedResult> {
        if (feeds.isEmpty()) return emptyList()

        val context = loadContext(feeds, viewerId, hiddenMemberIdsOf)
        return feeds.map { buildFeedResult(it, context) }
    }

    private fun loadContext(
        feeds: List<Feed>,
        viewerId: Long?,
        hiddenMemberIdsOf: () -> Set<Long>
    ): FeedAssemblyContext {
        val feedIds = feeds.map { it.requireId() }
        val feedIdValues = feedIds.map { it.value }
        val tagsByFeedId = feedTagRepository.findByFeedIds(feedIds).groupBy { it.feedId.value }
        val hiddenMemberIds = hiddenMemberIdsOf()
        val firstComments = feedCommentRepository.findFirstCommentsByFeedIds(feedIds, hiddenMemberIds)
        val authors = memberRoleReader.findMembers(feeds.mapNotNull { it.memberId })

        return FeedAssemblyContext(
            imagesByFeedId = feedImageRepository.findByFeedIds(feedIds).groupBy { it.feedId.value },
            tagsByFeedId = tagsByFeedId,
            contestTagTitles = contestTagTitles(tagsByFeedId.values.flatten()),
            authorsById = authors,
            rolesById = memberRoleReader.findRoles(authors.values),
            boardTitlesById = loadBoardTitles(feeds.map { it.boardId }),
            firstCommentByFeedId = firstComments,
            commentAuthorsById = memberRoleReader.findMembers(firstComments.values.mapNotNull { it.memberId }),
            likeCountByFeedId = likeFeedRepository.countByTargetIdIn(feedIdValues),
            commentCountByFeedId = feedCommentRepository.countByFeedIdIn(feedIds, hiddenMemberIds),
            likedFeedIds = loadLikedFeedIds(viewerId, feedIdValues)
        )
    }

    private fun buildFeedResult(feed: Feed, context: FeedAssemblyContext): FeedResult {
        val feedId = feed.requireId().value
        val images = context.imagesByFeedId[feedId] ?: emptyList()
        val tags = context.tagsByFeedId[feedId] ?: emptyList()

        return FeedResult(
            id = feedId,
            author = buildAuthorResult(feed, context),
            board = context.boardTitlesById[feed.boardId] ?: missingBoardTitle(feedId, feed.boardId),
            createdAt = feed.createdAt,
            title = feed.title,
            content = feed.content,
            images = images.map { FeedImageResult(it.requireId().value, it.url, it.width, it.height) },
            tags = tags.map { TagResult(it.title, it.title in context.contestTagTitles) },
            likeCount = context.likeCountByFeedId[feedId] ?: 0,
            isLiked = feedId in context.likedFeedIds,
            commentCount = context.commentCountByFeedId[feedId] ?: 0,
            comment = buildCommentPreview(feedId, context)
        )
    }

    private fun buildCommentPreview(feedId: Long, context: FeedAssemblyContext): CommentPreviewResult {
        val firstComment = context.firstCommentByFeedId[feedId]
        val author = firstComment?.memberId?.let { context.commentAuthorsById[it] }
        return CommentPreviewResult(
            profileImage = author?.profileImage,
            content = firstComment?.content ?: ""
        )
    }

    private fun buildAuthorResult(feed: Feed, context: FeedAssemblyContext): AuthorResult? {
        val member = feed.memberId?.let { context.authorsById[it] } ?: return null
        return AuthorResult(
            memberId = member.memberId,
            nickname = member.nickname,
            profileImage = member.profileImage,
            role = member.roleId?.let { context.rolesById[it] }
        )
    }

    private fun loadBoardTitles(boardIds: List<Long>): Map<Long, String> {
        val ids = boardIds.distinct().map { BoardId(it) }
        if (ids.isEmpty()) return emptyMap()
        return boardRepository.findByIds(ids).associate { it.id.value to it.title }
    }

    private fun contestTagTitles(feedTags: List<FeedTag>): Set<String> {
        val titles = feedTags.map { it.title }.distinct()
        if (titles.isEmpty()) return emptySet()
        return feedContestTagPort.findContestTagTitles(titles)
    }

    private fun loadLikedFeedIds(viewerId: Long?, feedIds: List<Long>): Set<Long> {
        if (viewerId == null) return emptySet()
        return likeFeedRepository.findLikedIds(viewerId, feedIds)
    }

    private fun missingBoardTitle(feedId: Long, boardId: Long): String {
        log.warn(MISSING_BOARD, feedId, boardId)
        return ""
    }

    private data class FeedAssemblyContext(
        val imagesByFeedId: Map<Long, List<FeedImage>>,
        val tagsByFeedId: Map<Long, List<FeedTag>>,
        val contestTagTitles: Set<String>,
        val authorsById: Map<Long, Member>,
        val rolesById: Map<Long, RoleResult>,
        val boardTitlesById: Map<Long, String>,
        val firstCommentByFeedId: Map<Long, FeedComment>,
        val commentAuthorsById: Map<Long, Member>,
        val likeCountByFeedId: Map<Long, Int>,
        val commentCountByFeedId: Map<Long, Int>,
        val likedFeedIds: Set<Long>
    )

    companion object {
        private val log = LoggerFactory.getLogger(FeedResultAssembler::class.java)
        private const val MISSING_BOARD = "피드 목록에서 게시판을 찾지 못해 board를 빈 문자열로 냅니다: feedId={}, boardId={}"
    }
}
