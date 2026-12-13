package com.example.mykku.board.domain.entity

import com.example.mykku.board.domain.vo.BoardId
import java.time.LocalDateTime

class Board private constructor(
    val id: BoardId,
    title: String,
    logo: String,
    displayOrder: Int,
    val pinnedFeedId: Long?,
    val createdAt: LocalDateTime,
    updatedAt: LocalDateTime
) {
    var title: String = title
        private set

    var logo: String = logo
        private set

    var displayOrder: Int = displayOrder
        private set

    var updatedAt: LocalDateTime = updatedAt
        private set

    fun update(newTitle: String, newLogo: String?) {
        title = newTitle
        newLogo?.let { logo = it }
        updatedAt = LocalDateTime.now()
    }

    fun placeAt(newDisplayOrder: Int) {
        displayOrder = newDisplayOrder
    }

    companion object {
        fun create(
            title: String,
            logo: String,
            displayOrder: Int
        ): Board {
            val now = LocalDateTime.now()
            return Board(
                id = BoardId(0L),
                title = title,
                logo = logo,
                displayOrder = displayOrder,
                pinnedFeedId = null,
                createdAt = now,
                updatedAt = now
            )
        }

        fun reconstitute(
            id: BoardId,
            title: String,
            logo: String,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime,
            displayOrder: Int = 0,
            pinnedFeedId: Long? = null
        ): Board = Board(
            id = id,
            title = title,
            logo = logo,
            displayOrder = displayOrder,
            pinnedFeedId = pinnedFeedId,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }
}
