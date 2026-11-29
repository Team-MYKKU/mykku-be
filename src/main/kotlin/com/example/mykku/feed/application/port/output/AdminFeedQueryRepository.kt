package com.example.mykku.feed.application.port.output

import com.example.mykku.feed.application.dto.AdminBoardFeedCountResult
import com.example.mykku.feed.application.dto.AdminFeedListItem
import com.example.mykku.feed.domain.vo.BoardFeedFilter
import com.example.mykku.feed.domain.vo.FeedId
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable

interface AdminFeedQueryRepository {
    fun findPage(boardId: Long, filter: BoardFeedFilter, pageable: Pageable): Page<AdminFeedListItem>
    fun countWithMaxId(boardId: Long, filter: BoardFeedFilter): AdminBoardFeedCountResult
    fun count(boardId: Long, filter: BoardFeedFilter, maxFeedId: Long?): Long
    fun findNewestIds(boardId: Long, filter: BoardFeedFilter, maxFeedId: Long?, limit: Int): List<FeedId>
}
