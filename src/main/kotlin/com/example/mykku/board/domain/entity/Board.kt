package com.example.mykku.board.domain.entity

import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardException
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.time.DomainClock
import java.time.LocalDateTime

class Board private constructor(
    val id: BoardId,
    title: String,
    logo: String,
    displayOrder: Int,
    val pinnedFeedId: Long?,
    val createdAt: LocalDateTime,
    updatedAt: LocalDateTime,
    val visibility: ContentVisibility
) {
    var title: String = title
        private set

    var logo: String = logo
        private set

    val displayOrder: Int = displayOrder

    var updatedAt: LocalDateTime = updatedAt
        private set

    fun update(newTitle: String, newLogo: String?) {
        title = newTitle
        newLogo?.let { logo = it }
        updatedAt = DomainClock.now()
    }

    fun isVisibleTo(scope: ViewerScope): Boolean = scope.canSee(visibility)

    fun requireVisibleTo(scope: ViewerScope) {
        if (!isVisibleTo(scope)) throw BoardException.boardNotFound()
    }

    companion object {
        fun create(
            title: String,
            logo: String,
            displayOrder: Int,
            visibility: ContentVisibility
        ): Board {
            val now = DomainClock.now()
            return Board(
                id = BoardId(0L),
                title = title,
                logo = logo,
                displayOrder = displayOrder,
                pinnedFeedId = null,
                createdAt = now,
                updatedAt = now,
                visibility = visibility
            )
        }

        fun reconstitute(
            id: BoardId,
            title: String,
            logo: String,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime,
            displayOrder: Int = 0,
            pinnedFeedId: Long? = null,
            visibility: ContentVisibility
        ): Board = Board(
            id = id,
            title = title,
            logo = logo,
            displayOrder = displayOrder,
            pinnedFeedId = pinnedFeedId,
            createdAt = createdAt,
            updatedAt = updatedAt,
            visibility = visibility
        )
    }
}
