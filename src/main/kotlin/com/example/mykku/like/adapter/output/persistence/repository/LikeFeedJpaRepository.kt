package com.example.mykku.like.adapter.output.persistence.repository

import com.example.mykku.common.adapter.persistence.IdCountRow
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface LikeFeedJpaRepository : JpaRepository<LikeFeedJpaEntity, Long> {
    fun existsByMemberIdAndFeedId(memberId: Long, feedId: Long): Boolean

    @Modifying
    @Query(
        value = "DELETE /*+ INDEX(like_feed unique_like_feed) */ FROM like_feed " +
            "WHERE member_id = :memberId AND feed_id = :feedId",
        nativeQuery = true
    )
    fun bulkDeleteByMemberIdAndFeedId(@Param("memberId") memberId: Long, @Param("feedId") feedId: Long): Int

    fun countByFeedId(feedId: Long): Long

    @Query("SELECT l.id FROM LikeFeedJpaEntity l WHERE l.feed.id = :feedId")
    fun findIdsByFeedId(@Param("feedId") feedId: Long): List<Long>

    @Modifying(flushAutomatically = true)
    @Query(value = "DELETE /*+ INDEX(like_feed PRIMARY) */ FROM like_feed WHERE id IN (:ids)", nativeQuery = true)
    fun bulkDeleteByIdIn(@Param("ids") ids: List<Long>): Int

    @Query(
        """
        SELECT l.feed.id AS entityId, COUNT(l) AS countValue
        FROM LikeFeedJpaEntity l
        WHERE l.feed.id IN :feedIds
        GROUP BY l.feed.id
        """
    )
    fun countGroupedByFeedIdIn(@Param("feedIds") feedIds: List<Long>): List<IdCountRow>

    @Query(
        """
        SELECT l.feed.id
        FROM LikeFeedJpaEntity l
        WHERE l.member.id = :memberId AND l.feed.id IN :feedIds
        """
    )
    fun findLikedFeedIds(@Param("memberId") memberId: Long, @Param("feedIds") feedIds: List<Long>): List<Long>
}
