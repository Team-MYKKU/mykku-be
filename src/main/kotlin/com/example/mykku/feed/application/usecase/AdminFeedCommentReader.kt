package com.example.mykku.feed.application.usecase

import com.example.mykku.feed.application.dto.AdminFeedAuthorResult
import com.example.mykku.feed.application.dto.AdminFeedCommentResult
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.like.application.port.output.LikeFeedCommentRepository
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import org.springframework.stereotype.Component

@Component
class AdminFeedCommentReader(
    private val feedCommentRepository: FeedCommentRepository,
    private val memberRepository: MemberRepository,
    private val likeFeedCommentRepository: LikeFeedCommentRepository
) {

    fun read(feedId: FeedId): List<AdminFeedCommentResult> {
        val comments = feedCommentRepository.findAllByFeedId(feedId)
        if (comments.isEmpty()) return emptyList()
        val authors = loadAuthors(comments.mapNotNull { it.memberId })
        val likeCounts = likeFeedCommentRepository.countByTargetIdIn(comments.map { it.requireId().value })
        return AdminFeedCommentTree.flatten(comments).map { toResult(it, authors, likeCounts) }
    }

    private fun loadAuthors(memberIds: List<Long>): Map<Long, Member> {
        if (memberIds.isEmpty()) return emptyMap()
        return memberRepository.findByIds(memberIds.distinct().map { MemberPk.of(it) }).associateBy { it.id.value }
    }

    private fun toResult(
        node: AdminFeedCommentTree.Node,
        authors: Map<Long, Member>,
        likeCounts: Map<Long, Int>
    ): AdminFeedCommentResult {
        val comment = node.comment
        return AdminFeedCommentResult(
            id = comment.requireId().value,
            depth = node.depth,
            descendantCount = node.descendantCount,
            content = comment.content,
            author = AdminFeedAuthorResult.of(comment.memberId?.let { authors[it] }),
            likeCount = likeCounts[comment.requireId().value] ?: 0,
            createdAt = comment.createdAt
        )
    }
}
