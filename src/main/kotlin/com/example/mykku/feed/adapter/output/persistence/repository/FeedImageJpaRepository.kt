package com.example.mykku.feed.adapter.output.persistence.repository

import com.example.mykku.feed.adapter.output.persistence.FeedImageRefRow
import com.example.mykku.feed.adapter.output.persistence.FeedThumbnailRow
import com.example.mykku.feed.adapter.output.persistence.entity.FeedImageJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface FeedImageJpaRepository : JpaRepository<FeedImageJpaEntity, Long> {
    fun findByFeedOrderByIdAsc(feed: FeedJpaEntity): List<FeedImageJpaEntity>
    fun findByFeedInOrderByFeedIdAscIdAsc(feeds: List<FeedJpaEntity>): List<FeedImageJpaEntity>

    @Query("""
        SELECT fi.feed.id AS feedId, fi.url AS url
        FROM FeedImageJpaEntity fi
        WHERE fi.feed.id IN :feedIds
        AND fi.id = (
            SELECT MIN(candidate.id) FROM FeedImageJpaEntity candidate
            WHERE candidate.feed.id = fi.feed.id
        )
    """)
    fun findThumbnailsByFeedIdIn(@Param("feedIds") feedIds: List<Long>): List<FeedThumbnailRow>

    fun findAllByIdInAndFeed(ids: List<Long>, feed: FeedJpaEntity): List<FeedImageJpaEntity>

    @Query("SELECT COUNT(fi) FROM FeedImageJpaEntity fi WHERE fi.feed.id = :feedId")
    fun countByFeedId(@Param("feedId") feedId: Long): Long

    @Query("SELECT COUNT(fi) FROM FeedImageJpaEntity fi WHERE fi.id IN :ids AND fi.feed.id = :feedId")
    fun countByIdInAndFeedId(@Param("ids") ids: List<Long>, @Param("feedId") feedId: Long): Long

    @Query("SELECT fi.id AS id, fi.url AS url FROM FeedImageJpaEntity fi WHERE fi.feed.id = :feedId ORDER BY fi.id")
    fun findRefsByFeedId(@Param("feedId") feedId: Long): List<FeedImageRefRow>

    @Modifying(flushAutomatically = true)
    @Query(value = "DELETE /*+ INDEX(feed_image PRIMARY) */ FROM feed_image WHERE id IN (:ids)", nativeQuery = true)
    fun bulkDeleteByIdIn(@Param("ids") ids: List<Long>): Int
}
