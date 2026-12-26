package com.example.mykku.feed.application.port.output

import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable

interface FeedRepository {
    fun save(feed: Feed, boardId: Long, memberPk: Long): Feed
    fun update(feed: Feed): Feed
    fun findById(id: FeedId): Feed?
    fun findByIdOrThrow(id: FeedId): Feed
    fun findByIdForUpdate(id: FeedId): Feed?
    fun findOwner(id: FeedId): FeedOwner?
    fun findBoardVisibilityById(id: FeedId): ContentVisibility?
    fun findByBoardId(boardId: Long, pageable: Pageable): Page<Feed>
    fun findAllByIds(ids: List<FeedId>): List<Feed>
    fun findAllByIdsForUpdate(ids: List<FeedId>): List<Feed>
    fun findByMemberPkExcludingBoards(memberPk: Long, excludedBoardIds: Set<BoardId>, pageable: Pageable): Page<Feed>
    fun findIdsInBoards(feedIds: List<FeedId>, boardIds: Set<BoardId>): Set<FeedId>
    fun findPopularFeedsByBoardId(boardId: Long, limit: Int, daysAgo: Int): List<Feed>
    fun delete(feed: Feed)
    fun findIdsByBoardId(boardId: Long): List<FeedId>
    fun countByBoardIdIn(boardIds: List<Long>): Map<Long, Int>
    fun moveAllToBoard(fromBoardId: Long, toBoardId: Long): Int
}
