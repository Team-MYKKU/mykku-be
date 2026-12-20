package com.example.mykku.feed.adapter.output.persistence

import com.example.mykku.common.adapter.persistence.toCountMap
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.domain.entity.FeedComment
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository

@Repository
class FeedCommentRepositoryAdapter(
    private val feedCommentJpaRepository: FeedCommentJpaRepository,
    private val feedJpaRepository: FeedJpaRepository,
    private val memberJpaRepository: MemberJpaRepository
) : FeedCommentRepository {

    private val log = LoggerFactory.getLogger(FeedCommentRepositoryAdapter::class.java)

    override fun save(feedComment: FeedComment): FeedComment {
        check(feedComment.id == null) { "이미 저장된 피드 댓글은 update로 수정합니다: ${feedComment.id?.value}" }
        val memberPk = checkNotNull(feedComment.memberPk) { "작성자 없는 피드 댓글은 새로 저장할 수 없습니다" }
        val parentComment = feedComment.parentCommentId?.let { feedCommentJpaRepository.findByIdOrNull(it.value) }
        warnIfParentInOtherFeed(feedComment.feedId, parentComment, memberPk)
        val jpaEntity = FeedCommentJpaEntity.fromDomain(
            feedComment = feedComment,
            feed = feedJpaRepository.getReferenceById(feedComment.feedId.value),
            member = memberJpaRepository.getReferenceById(memberPk),
            parentComment = parentComment
        )
        return feedCommentJpaRepository.save(jpaEntity).toDomain()
    }

    override fun update(feedComment: FeedComment): FeedComment {
        val id = requirePersistedId(feedComment.id?.value, "FeedComment")
        val jpaEntity = feedCommentJpaRepository.findByIdOrNull(id)
            ?: throw IllegalStateException("수정할 피드 댓글 행이 없습니다: $id")
        jpaEntity.updateContent(feedComment.content, feedComment.updatedAt)
        return feedCommentJpaRepository.save(jpaEntity).toDomain()
    }

    private fun warnIfParentInOtherFeed(feedId: FeedId, parentComment: FeedCommentJpaEntity?, memberPk: Long) {
        val parent = parentComment ?: return
        val parentFeedId = parent.feed.id
        if (parentFeedId == feedId.value) return
        log.warn(CROSS_FEED_PARENT_REPLY, feedId.value, parent.id, parentFeedId, memberPk)
    }

    override fun findById(id: FeedCommentId): FeedComment? {
        return feedCommentJpaRepository.findById(id.value)
            .map { it.toDomain() }
            .orElse(null)
    }

    override fun findByIdOrThrow(id: FeedCommentId): FeedComment {
        return feedCommentJpaRepository.findById(id.value)
            .map { it.toDomain() }
            .orElseThrow { FeedException.feedCommentNotFound() }
    }

    override fun findByFeedIdAndParentCommentIsNull(
        feedId: FeedId,
        excludedMemberPks: Set<Long>,
        pageable: Pageable
    ): Page<FeedComment> {
        val page = if (excludedMemberPks.isEmpty()) {
            feedCommentJpaRepository.findTopLevelByFeedId(feedId.value, pageable)
        } else {
            feedCommentJpaRepository.findTopLevelByFeedIdExcludingMembers(feedId.value, excludedMemberPks, pageable)
        }
        return page.map { it.toDomain() }
    }

    override fun findFirstCommentsByFeedIds(
        feedIds: List<FeedId>,
        excludedMemberPks: Set<Long>
    ): Map<Long, FeedComment> {
        if (feedIds.isEmpty()) return emptyMap()
        val ids = feedIds.map { it.value }
        val comments = if (excludedMemberPks.isEmpty()) {
            feedCommentJpaRepository.findFirstCommentsByFeedIds(ids)
        } else {
            feedCommentJpaRepository.findFirstCommentsByFeedIdsExcludingMembers(ids, excludedMemberPks)
        }
        return comments.associate { requirePersistedId(it.feed.id, "FeedJpaEntity") to it.toDomain() }
    }

    override fun findByParentCommentIds(parentCommentIds: List<FeedCommentId>): List<FeedComment> {
        if (parentCommentIds.isEmpty()) return emptyList()
        return feedCommentJpaRepository.findByParentCommentIdIn(parentCommentIds.map { it.value }).map { it.toDomain() }
    }

    override fun countByFeedId(feedId: FeedId, excludedMemberPks: Set<Long>): Long {
        if (excludedMemberPks.isEmpty()) return feedCommentJpaRepository.countByFeedId(feedId.value)
        return feedCommentJpaRepository.countByFeedIdExcludingMembers(feedId.value, excludedMemberPks)
    }

    override fun countByFeedIdIn(feedIds: List<FeedId>, excludedMemberPks: Set<Long>): Map<Long, Int> {
        if (feedIds.isEmpty()) return emptyMap()
        val ids = feedIds.map { it.value }
        val rows = if (excludedMemberPks.isEmpty()) {
            feedCommentJpaRepository.countGroupedByFeedIdIn(ids)
        } else {
            feedCommentJpaRepository.countGroupedByFeedIdInExcludingMembers(ids, excludedMemberPks)
        }
        return rows.toCountMap()
    }

    override fun findAllByFeedId(feedId: FeedId): List<FeedComment> {
        return feedCommentJpaRepository.findAllByFeedId(feedId.value).map { it.toDomain() }
    }

    override fun delete(feedComment: FeedComment) {
        val id = feedComment.id?.value ?: return
        feedCommentJpaRepository.deleteById(id)
    }

    override fun deleteAllByIds(ids: List<FeedCommentId>) {
        if (ids.isEmpty()) return
        feedCommentJpaRepository.deleteAllByIdIn(ids.map { it.value })
    }

    override fun deleteAllRepliesFirst(comments: List<FeedComment>) {
        val entities = comments.map { feedCommentJpaRepository.getReferenceById(it.requireId().value) }
        feedCommentJpaRepository.deleteAll(sortRepliesFirst(entities))
        feedCommentJpaRepository.flush()
    }

    private fun sortRepliesFirst(comments: List<FeedCommentJpaEntity>): List<FeedCommentJpaEntity> {
        val parentIds = comments.associate { it.id to it.parentComment?.id }
        return comments.sortedByDescending { depthOf(it.id, parentIds) }
    }

    private fun depthOf(commentId: Long?, parentIds: Map<Long?, Long?>): Int {
        var depth = 0
        var parentId = parentIds[commentId]
        while (parentId != null && depth < parentIds.size) {
            depth++
            parentId = parentIds[parentId]
        }
        return depth
    }

    private companion object {
        const val CROSS_FEED_PARENT_REPLY =
            "다른 피드의 댓글을 부모로 한 답글을 저장합니다: feedId={}, parentCommentId={}, parentFeedId={}, memberId={}"
    }
}
