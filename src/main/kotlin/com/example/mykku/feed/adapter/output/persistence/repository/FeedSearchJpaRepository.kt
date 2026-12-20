package com.example.mykku.feed.adapter.output.persistence.repository

import com.example.mykku.feed.adapter.output.persistence.BoardMatchRow
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import org.springframework.data.repository.query.Param

private const val SEARCH_CONDITION = """
    (LOCATE(:keyword, collate(lower(f.title) as utf8mb4_bin)) > 0
        OR LOCATE(:keyword, collate(lower(f.content) as utf8mb4_bin)) > 0)
    AND NOT EXISTS (
        SELECT 1 FROM MemberBlockJpaEntity mb
        WHERE (mb.blocker.id = :viewerId AND mb.blocked = f.member)
            OR (mb.blocked.id = :viewerId AND mb.blocker = f.member)
    )
    AND NOT EXISTS (
        SELECT 1 FROM KeywordBlockJpaEntity kb
        WHERE kb.member.id = :viewerId
            AND (LOCATE(collate(kb.keyword as utf8mb4_bin), collate(lower(f.title) as utf8mb4_bin)) > 0
                OR LOCATE(collate(kb.keyword as utf8mb4_bin), collate(lower(f.content) as utf8mb4_bin)) > 0)
    )
"""

private const val NATIVE_SEARCH_CONDITION = """
    (LOCATE(:keyword, LOWER(f.title) COLLATE utf8mb4_bin) > 0
        OR LOCATE(:keyword, LOWER(f.content) COLLATE utf8mb4_bin) > 0)
    AND NOT EXISTS (
        SELECT 1 FROM member_block mb
        WHERE (mb.blocker_id = :viewerId AND mb.blocked_id = f.member_id)
            OR (mb.blocked_id = :viewerId AND mb.blocker_id = f.member_id)
    )
    AND NOT EXISTS (
        SELECT 1 FROM keyword_block kb
        WHERE kb.member_id = :viewerId
            AND (LOCATE(kb.keyword COLLATE utf8mb4_bin, LOWER(f.title) COLLATE utf8mb4_bin) > 0
                OR LOCATE(kb.keyword COLLATE utf8mb4_bin, LOWER(f.content) COLLATE utf8mb4_bin) > 0)
    )
"""

interface FeedSearchJpaRepository : Repository<FeedJpaEntity, Long> {

    @Query("""
        SELECT f.board.id AS boardId, COUNT(f) AS matchCount, MAX(f.createdAt) AS latestCreatedAt
        FROM FeedJpaEntity f
        WHERE $SEARCH_CONDITION
        GROUP BY f.board.id
    """)
    fun summarizeByBoard(
        @Param("keyword") keyword: String,
        @Param("viewerId") viewerId: Long?
    ): List<BoardMatchRow>

    @Query(
        value = """
            SELECT feed.* FROM feed
            JOIN (
                SELECT f.id, ROW_NUMBER() OVER (PARTITION BY f.board_id ORDER BY f.created_at DESC, f.id DESC) AS rn
                FROM feed f
                WHERE f.board_id IN (:boardIds) AND $NATIVE_SEARCH_CONDITION
            ) ranked ON ranked.id = feed.id
            WHERE ranked.rn <= :limit
            ORDER BY feed.board_id, feed.created_at DESC, feed.id DESC
        """,
        nativeQuery = true
    )
    fun findTopPerBoard(
        @Param("keyword") keyword: String,
        @Param("viewerId") viewerId: Long?,
        @Param("boardIds") boardIds: Collection<Long>,
        @Param("limit") limit: Int
    ): List<FeedJpaEntity>

    @Query(
        value = """
            SELECT f FROM FeedJpaEntity f
            WHERE f.board.id = :boardId AND $SEARCH_CONDITION
            ORDER BY f.createdAt DESC, f.id DESC
        """,
        countQuery = """
            SELECT COUNT(f) FROM FeedJpaEntity f
            WHERE f.board.id = :boardId AND $SEARCH_CONDITION
        """
    )
    fun findByBoard(
        @Param("keyword") keyword: String,
        @Param("viewerId") viewerId: Long?,
        @Param("boardId") boardId: Long,
        pageable: Pageable
    ): Page<FeedJpaEntity>
}
