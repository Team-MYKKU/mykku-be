package com.example.mykku.feed.application.usecase

import com.example.mykku.feed.application.dto.GetFeedsByIdsQuery
import com.example.mykku.feed.application.dto.PagedFeedsResult
import com.example.mykku.feed.application.port.input.GetFeedsByIdsUseCase
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class GetFeedsByIdsUseCaseImpl(
    private val feedRepository: FeedRepository,
    private val feedResultAssembler: FeedResultAssembler
) : GetFeedsByIdsUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetFeedsByIdsQuery): PagedFeedsResult {
        val sortedFeeds = feedRepository.findAllByIds(query.feedIds).sortedByDescending { it.createdAt }
        val pageable = query.pageable

        return PagedFeedsResult(
            feeds = feedResultAssembler.assemble(pageOf(sortedFeeds, pageable), query.viewerPk),
            currentPage = pageable.pageNumber,
            totalPages = totalPagesOf(sortedFeeds.size, pageable.pageSize),
            totalElements = sortedFeeds.size.toLong(),
            size = pageable.pageSize,
            hasNext = endIndexOf(sortedFeeds.size, pageable) < sortedFeeds.size,
            hasPrevious = pageable.pageNumber > 0
        )
    }

    private fun pageOf(feeds: List<Feed>, pageable: Pageable): List<Feed> {
        val start = pageable.pageNumber * pageable.pageSize
        if (start >= feeds.size) return emptyList()
        return feeds.subList(start, endIndexOf(feeds.size, pageable))
    }

    private fun endIndexOf(totalSize: Int, pageable: Pageable): Int {
        val start = pageable.pageNumber * pageable.pageSize
        return minOf(start + pageable.pageSize, totalSize)
    }

    private fun totalPagesOf(totalSize: Int, pageSize: Int): Int {
        if (totalSize == 0) return 0
        return (totalSize + pageSize - 1) / pageSize
    }
}
