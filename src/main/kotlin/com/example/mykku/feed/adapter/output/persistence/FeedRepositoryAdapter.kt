package com.example.mykku.feed.adapter.output.persistence

import com.example.mykku.board.adapter.output.persistence.repository.BoardJpaRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.adapter.persistence.toCountMap
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.application.port.output.FeedOwner
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Repository
import java.time.Clock
import java.time.LocalDateTime

@Repository
class FeedRepositoryAdapter(
    private val clock: Clock,
    private val feedJpaRepository: FeedJpaRepository,
    private val boardJpaRepository: BoardJpaRepository,
    private val memberJpaRepository: MemberJpaRepository
) : FeedRepository {

    companion object {
        const val DEFAULT_POPULAR_FEEDS_LIMIT = 3
        const val DEFAULT_POPULAR_FEEDS_DAYS_AGO = 7
    }

    override fun save(feed: Feed, boardId: Long, memberPk: Long): Feed {
        val board = boardJpaRepository.findById(boardId)
            .orElseThrow { IllegalArgumentException("Board not found: $boardId") }
        val member = memberJpaRepository.findById(memberPk)
            .orElseThrow { IllegalArgumentException("Member not found: $memberPk") }
        val jpaEntity = FeedJpaEntity.fromDomain(feed, board, member)
        return feedJpaRepository.save(jpaEntity).toDomain()
    }

    override fun update(feed: Feed): Feed {
        val existing = feedJpaRepository.findById(feed.requireId().value)
            .orElseThrow { FeedException.feedNotFound() }
        existing.title = feed.title
        existing.content = feed.content
        return feedJpaRepository.save(existing).toDomain()
    }

    override fun findById(id: FeedId): Feed? {
        return feedJpaRepository.findById(id.value)
            .map { it.toDomain() }
            .orElse(null)
    }

    override fun findByIdOrThrow(id: FeedId): Feed {
        return feedJpaRepository.findById(id.value)
            .map { it.toDomain() }
            .orElseThrow { FeedException.feedNotFound() }
    }

    override fun findByIdForUpdate(id: FeedId): Feed? = feedJpaRepository.findByIdForUpdate(id.value)?.toDomain()

    override fun findOwner(id: FeedId): FeedOwner? =
        feedJpaRepository.findOwnerById(id.value)?.let { FeedOwner(it.getMemberId()) }

    override fun findBoardVisibilityById(id: FeedId): ContentVisibility? =
        feedJpaRepository.findBoardVisibilityByFeedId(id.value)

    override fun findByBoardId(boardId: Long, pageable: Pageable): Page<Feed> {
        val board = boardJpaRepository.findById(boardId)
            .orElseThrow { IllegalArgumentException("Board not found") }
        return feedJpaRepository.findAllByBoardOrderByCreatedAtDesc(board, pageable)
            .map { it.toDomain() }
    }

    override fun findAllByIds(ids: List<FeedId>): List<Feed> {
        if (ids.isEmpty()) return emptyList()
        return feedJpaRepository.findAllByIdIn(ids.map { it.value })
            .map { it.toDomain() }
    }

    override fun findAllByIdsForUpdate(ids: List<FeedId>): List<Feed> =
        ids.map { it.value }.distinct().sorted().mapNotNull { feedJpaRepository.findByIdForUpdate(it)?.toDomain() }

    override fun findByMemberPkExcludingBoards(
        memberPk: Long,
        excludedBoardIds: Set<BoardId>,
        pageable: Pageable
    ): Page<Feed> {
        val page = if (excludedBoardIds.isEmpty()) {
            feedJpaRepository.findAllByMemberIdOrderByCreatedAtDesc(memberPk, pageable)
        } else {
            val boardIds = excludedBoardIds.map { it.value }
            feedJpaRepository.findAllByMemberIdAndBoardIdNotInOrderByCreatedAtDesc(memberPk, boardIds, pageable)
        }
        return page.map { it.toDomain() }
    }

    override fun findIdsInBoards(feedIds: List<FeedId>, boardIds: Set<BoardId>): Set<FeedId> {
        if (feedIds.isEmpty() || boardIds.isEmpty()) return emptySet()
        return feedJpaRepository.findIdsByIdInAndBoardIdIn(feedIds.map { it.value }, boardIds.map { it.value })
            .mapTo(HashSet()) { FeedId.of(it) }
    }

    override fun findPopularFeedsByBoardId(boardId: Long, limit: Int, daysAgo: Int): List<Feed> {
        val board = boardJpaRepository.findById(boardId)
            .orElseThrow { IllegalArgumentException("Board not found") }
        val since = LocalDateTime.now(clock).minusDays(daysAgo.toLong())
        val pageable = PageRequest.of(0, limit)
        return feedJpaRepository.findPopularFeedsByBoardSince(board, since, pageable)
            .map { it.toDomain() }
    }

    override fun findIdsByBoardId(boardId: Long): List<FeedId> =
        feedJpaRepository.findIdsByBoardIdOrderByIdAsc(boardId).map { FeedId.of(it) }

    override fun countByBoardIdIn(boardIds: List<Long>): Map<Long, Int> {
        if (boardIds.isEmpty()) return emptyMap()
        return feedJpaRepository.countGroupedByBoardIdIn(boardIds).toCountMap()
    }

    override fun moveAllToBoard(fromBoardId: Long, toBoardId: Long): Int {
        return feedJpaRepository.moveAllToBoard(fromBoardId, toBoardId)
    }

    override fun delete(feed: Feed) {
        val jpaEntity = feedJpaRepository.findById(feed.requireId().value)
            .orElseThrow { FeedException.feedNotFound() }
        feedJpaRepository.delete(jpaEntity)
    }
}
