package com.example.mykku.like.adapter.output.persistence.repository

import com.example.mykku.common.adapter.persistence.IdCountRow
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedCommentJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface LikeFeedCommentJpaRepository : JpaRepository<LikeFeedCommentJpaEntity, Long> {
    fun existsByMemberIdAndFeedCommentId(memberId: Long, feedCommentId: Long): Boolean

    @Modifying
    @Query(
        value = "DELETE /*+ INDEX(like_feed_comment unique_like_feed_comment) */ FROM like_feed_comment " +
            "WHERE member_id = :memberId AND feed_comment_id = :feedCommentId",
        nativeQuery = true
    )
    fun bulkDeleteByMemberIdAndFeedCommentId(
        @Param("memberId") memberId: Long,
        @Param("feedCommentId") feedCommentId: Long
    ): Int

    @Query("SELECT l.id FROM LikeFeedCommentJpaEntity l WHERE l.feedComment.id IN :feedCommentIds ORDER BY l.id")
    fun findIdsByFeedCommentIdIn(@Param("feedCommentIds") feedCommentIds: List<Long>): List<Long>

    @Query("SELECT l.id FROM LikeFeedCommentJpaEntity l WHERE l.feedComment.feed.id = :feedId ORDER BY l.id")
    fun findIdsByFeedId(@Param("feedId") feedId: Long): List<Long>

    @Modifying(flushAutomatically = true)
    @Query(
        value = "DELETE /*+ INDEX(like_feed_comment PRIMARY) */ FROM like_feed_comment WHERE id IN (:ids)",
        nativeQuery = true
    )
    fun bulkDeleteByIdIn(@Param("ids") ids: List<Long>): Int

    @Query(
        """
        SELECT l.feedComment.id AS entityId, COUNT(l) AS countValue
        FROM LikeFeedCommentJpaEntity l
        WHERE l.feedComment.id IN :feedCommentIds
        GROUP BY l.feedComment.id
        """
    )
    fun countGroupedByFeedCommentIdIn(@Param("feedCommentIds") feedCommentIds: List<Long>): List<IdCountRow>

    @Query(
        """
        SELECT l.feedComment.id
        FROM LikeFeedCommentJpaEntity l
        WHERE l.member.id = :memberId AND l.feedComment.id IN :feedCommentIds
        """
    )
    fun findLikedFeedCommentIds(
        @Param("memberId") memberId: Long,
        @Param("feedCommentIds") feedCommentIds: List<Long>
    ): List<Long>
}
