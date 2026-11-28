package com.example.mykku.feed.adapter.output.persistence

import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

private const val BOARD_FEED_FILTER = """
    f.board.id = :boardId
    AND (:createdBefore IS NULL OR f.createdAt < :createdBefore)
    AND (:keyword IS NULL OR LOCATE(:keyword, collate(lower(f.title) as utf8mb4_bin)) > 0)
"""

interface AdminFeedQueryJpaRepository : Repository<FeedJpaEntity, Long> {

    @Query(
        value = """
            SELECT f.id AS id, f.title AS title, f.createdAt AS createdAt,
                m.id AS authorPk, m.nickname AS authorNickname,
                (SELECT COUNT(l) FROM LikeFeedJpaEntity l WHERE l.feed = f) AS likeCount,
                (SELECT COUNT(c) FROM FeedCommentJpaEntity c WHERE c.feed = f) AS commentCount,
                (SELECT COUNT(i) FROM FeedImageJpaEntity i WHERE i.feed = f) AS imageCount
            FROM FeedJpaEntity f LEFT JOIN f.member m
            WHERE $BOARD_FEED_FILTER
            ORDER BY f.createdAt DESC, f.id DESC
        """,
        countQuery = "SELECT COUNT(f) FROM FeedJpaEntity f WHERE $BOARD_FEED_FILTER"
    )
    fun findPage(
        @Param("boardId") boardId: Long,
        @Param("createdBefore") createdBefore: LocalDateTime?,
        @Param("keyword") keyword: String?,
        pageable: Pageable
    ): Page<AdminFeedRow>

    @Query("SELECT COUNT(f) FROM FeedJpaEntity f WHERE $BOARD_FEED_FILTER")
    fun count(
        @Param("boardId") boardId: Long,
        @Param("createdBefore") createdBefore: LocalDateTime?,
        @Param("keyword") keyword: String?
    ): Long

    @Query("SELECT f.id FROM FeedJpaEntity f WHERE $BOARD_FEED_FILTER ORDER BY f.createdAt DESC, f.id DESC")
    fun findIds(
        @Param("boardId") boardId: Long,
        @Param("createdBefore") createdBefore: LocalDateTime?,
        @Param("keyword") keyword: String?,
        pageable: Pageable
    ): List<Long>
}
