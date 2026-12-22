package com.example.mykku.feed.adapter.output.persistence

import com.example.mykku.common.adapter.persistence.ChunkedIds
import com.example.mykku.feed.adapter.output.persistence.entity.FeedImageJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedImageJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.application.port.output.FeedImageRef
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.domain.entity.FeedImage
import com.example.mykku.feed.domain.vo.FeedId
import org.springframework.stereotype.Repository

@Repository
class FeedImageRepositoryAdapter(
    private val feedImageJpaRepository: FeedImageJpaRepository,
    private val feedJpaRepository: FeedJpaRepository
) : FeedImageRepository {

    override fun saveAll(feedImages: List<FeedImage>, feedId: FeedId): List<FeedImage> {
        if (feedImages.isEmpty()) return emptyList()
        val feed = feedJpaRepository.findById(feedId.value)
            .orElseThrow { IllegalArgumentException("Feed not found: ${feedId.value}") }
        val jpaEntities = feedImages.map { FeedImageJpaEntity.fromDomain(it, feed) }
        return feedImageJpaRepository.saveAll(jpaEntities).map { it.toDomain() }
    }

    override fun findByFeedId(feedId: FeedId): List<FeedImage> {
        val feed = feedJpaRepository.findById(feedId.value).orElse(null) ?: return emptyList()
        return feedImageJpaRepository.findByFeedOrderByIdAsc(feed).map { it.toDomain() }
    }

    override fun findByFeedIds(feedIds: List<FeedId>): List<FeedImage> {
        if (feedIds.isEmpty()) return emptyList()
        val feeds = feedJpaRepository.findAllById(feedIds.map { it.value })
        if (feeds.isEmpty()) return emptyList()
        return feedImageJpaRepository.findByFeedInOrderByFeedIdAscIdAsc(feeds).map { it.toDomain() }
    }

    override fun findThumbnailUrlsByFeedIds(feedIds: List<FeedId>): Map<FeedId, String> {
        if (feedIds.isEmpty()) return emptyMap()
        return feedImageJpaRepository.findThumbnailsByFeedIdIn(feedIds.map { it.value })
            .associate { FeedId.of(it.getFeedId()) to it.getUrl() }
    }

    override fun findAllByIdInAndFeedId(ids: List<Long>, feedId: FeedId): List<FeedImage> {
        if (ids.isEmpty()) return emptyList()
        val feed = feedJpaRepository.findById(feedId.value).orElse(null) ?: return emptyList()
        return feedImageJpaRepository.findAllByIdInAndFeed(ids, feed).map { it.toDomain() }
    }

    override fun countByFeedId(feedId: FeedId): Int = feedImageJpaRepository.countByFeedId(feedId.value).toInt()

    override fun countByIdInAndFeedId(ids: List<Long>, feedId: FeedId): Int {
        if (ids.isEmpty()) return 0
        return feedImageJpaRepository.countByIdInAndFeedId(ids, feedId.value).toInt()
    }

    override fun findRefsByFeedId(feedId: FeedId): List<FeedImageRef> =
        feedImageJpaRepository.findRefsByFeedId(feedId.value).map { FeedImageRef(it.getId(), it.getUrl()) }

    override fun deleteAllByIds(ids: List<Long>) {
        if (ids.isEmpty()) return
        feedImageJpaRepository.deleteAllById(ids)
    }

    override fun deleteAllByIdsExactly(ids: List<Long>) {
        ChunkedIds.deleteExactly(FeedImageJpaEntity::class.java, ids) { feedImageJpaRepository.bulkDeleteByIdIn(it) }
    }
}
