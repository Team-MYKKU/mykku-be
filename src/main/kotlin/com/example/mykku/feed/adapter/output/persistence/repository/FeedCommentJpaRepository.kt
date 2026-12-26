package com.example.mykku.feed.adapter.output.persistence.repository

import com.example.mykku.common.adapter.persistence.IdCountRow
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface FeedCommentJpaRepository : JpaRepository<FeedCommentJpaEntity, Long> {
    @Query(
        "SELECT b.visibility FROM FeedCommentJpaEntity fc LEFT JOIN fc.feed f LEFT JOIN f.board b " +
            "WHERE fc.id = :commentId"
    )
    fun findBoardVisibilityByCommentId(@Param("commentId") commentId: Long): ContentVisibility?

    @Query(
        value = "SELECT fc FROM FeedCommentJpaEntity fc LEFT JOIN FETCH fc.member " +
            "WHERE fc.feed.id = :feedId AND fc.parentComment IS NULL ORDER BY fc.createdAt DESC",
        countQuery = "SELECT COUNT(fc) FROM FeedCommentJpaEntity fc " +
            "WHERE fc.feed.id = :feedId AND fc.parentComment IS NULL"
    )
    fun findTopLevelByFeedId(
        @Param("feedId") feedId: Long,
        pageable: Pageable
    ): Page<FeedCommentJpaEntity>

    @Query(
        value = "SELECT fc FROM FeedCommentJpaEntity fc LEFT JOIN FETCH fc.member " +
            "WHERE fc.feed.id = :feedId AND fc.parentComment IS NULL " +
            "AND (fc.member IS NULL OR fc.member.id NOT IN :excludedMemberIds) ORDER BY fc.createdAt DESC",
        countQuery = "SELECT COUNT(fc) FROM FeedCommentJpaEntity fc " +
            "WHERE fc.feed.id = :feedId AND fc.parentComment IS NULL " +
            "AND (fc.member IS NULL OR fc.member.id NOT IN :excludedMemberIds)"
    )
    fun findTopLevelByFeedIdExcludingMembers(
        @Param("feedId") feedId: Long,
        @Param("excludedMemberIds") excludedMemberIds: Collection<Long>,
        pageable: Pageable
    ): Page<FeedCommentJpaEntity>

    @Query("""
        SELECT fc FROM FeedCommentJpaEntity fc
        LEFT JOIN FETCH fc.member
        WHERE fc.feed.id IN :feedIds
        AND fc.parentComment IS NULL
        AND fc.id = (
            SELECT MIN(fc2.id) FROM FeedCommentJpaEntity fc2
            WHERE fc2.feed.id = fc.feed.id AND fc2.parentComment IS NULL
        )
    """)
    fun findFirstCommentsByFeedIds(@Param("feedIds") feedIds: List<Long>): List<FeedCommentJpaEntity>

    @Query("""
        SELECT fc FROM FeedCommentJpaEntity fc
        LEFT JOIN FETCH fc.member
        WHERE fc.feed.id IN :feedIds
        AND fc.parentComment IS NULL
        AND fc.id = (
            SELECT MIN(fc2.id) FROM FeedCommentJpaEntity fc2
            LEFT JOIN fc2.member m2
            WHERE fc2.feed.id = fc.feed.id AND fc2.parentComment IS NULL
            AND (m2 IS NULL OR m2.id NOT IN :excludedMemberIds)
        )
    """)
    fun findFirstCommentsByFeedIdsExcludingMembers(
        @Param("feedIds") feedIds: List<Long>,
        @Param("excludedMemberIds") excludedMemberIds: Collection<Long>
    ): List<FeedCommentJpaEntity>

    @Query(
        "SELECT fc FROM FeedCommentJpaEntity fc LEFT JOIN FETCH fc.member " +
            "WHERE fc.parentComment.id IN :parentCommentIds ORDER BY fc.parentComment.id, fc.createdAt ASC, fc.id ASC"
    )
    fun findByParentCommentIdIn(
        @Param("parentCommentIds") parentCommentIds: List<Long>
    ): List<FeedCommentJpaEntity>

    fun countByFeedId(feedId: Long): Long

    @Query("""
        SELECT fc.feed.id AS entityId, COUNT(fc) AS countValue
        FROM FeedCommentJpaEntity fc
        WHERE fc.feed.id IN :feedIds
        GROUP BY fc.feed.id
    """)
    fun countGroupedByFeedIdIn(@Param("feedIds") feedIds: List<Long>): List<IdCountRow>

    @Query("""
        SELECT COUNT(fc) FROM FeedCommentJpaEntity fc
        LEFT JOIN fc.parentComment p
        WHERE fc.feed.id = :feedId
        AND (fc.member IS NULL OR fc.member.id NOT IN :excludedMemberIds)
        AND (p IS NULL OR p.member IS NULL OR p.member.id NOT IN :excludedMemberIds)
    """)
    fun countByFeedIdExcludingMembers(
        @Param("feedId") feedId: Long,
        @Param("excludedMemberIds") excludedMemberIds: Collection<Long>
    ): Long

    @Query("""
        SELECT fc.feed.id AS entityId, COUNT(fc) AS countValue
        FROM FeedCommentJpaEntity fc
        LEFT JOIN fc.parentComment p
        WHERE fc.feed.id IN :feedIds
        AND (fc.member IS NULL OR fc.member.id NOT IN :excludedMemberIds)
        AND (p IS NULL OR p.member IS NULL OR p.member.id NOT IN :excludedMemberIds)
        GROUP BY fc.feed.id
    """)
    fun countGroupedByFeedIdInExcludingMembers(
        @Param("feedIds") feedIds: List<Long>,
        @Param("excludedMemberIds") excludedMemberIds: Collection<Long>
    ): List<IdCountRow>

    fun findAllByFeedId(feedId: Long): List<FeedCommentJpaEntity>

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM FeedCommentJpaEntity fc WHERE fc.id IN :ids")
    fun deleteAllByIdIn(@Param("ids") ids: List<Long>)
}
