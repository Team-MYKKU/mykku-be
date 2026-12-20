package com.example.mykku.feed.adapter.output.persistence.repository

import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedTagJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface FeedTagJpaRepository : JpaRepository<FeedTagJpaEntity, Long> {
    fun findByFeedOrderByIdAsc(feed: FeedJpaEntity): List<FeedTagJpaEntity>
    fun findByFeedInOrderByFeedIdAscIdAsc(feeds: List<FeedJpaEntity>): List<FeedTagJpaEntity>

    fun deleteAllByFeed(feed: FeedJpaEntity)

    @Query("SELECT t.id FROM FeedTagJpaEntity t WHERE t.feed.id = :feedId")
    fun findIdsByFeedId(@Param("feedId") feedId: Long): List<Long>

    @Modifying(flushAutomatically = true)
    @Query(value = "DELETE /*+ INDEX(feed_tag PRIMARY) */ FROM feed_tag WHERE id IN (:ids)", nativeQuery = true)
    fun bulkDeleteByIdIn(@Param("ids") ids: List<Long>): Int
}
