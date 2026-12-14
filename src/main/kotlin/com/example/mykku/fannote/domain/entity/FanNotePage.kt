package com.example.mykku.fannote.domain.entity

import com.example.mykku.fannote.domain.vo.FanNoteId
import com.example.mykku.fannote.domain.vo.FanNotePageId

class FanNotePage private constructor(
    val id: FanNotePageId,
    val fanNoteId: Long,
    val pageNumber: Int,
    val imageUrl: String
) {
    companion object {
        fun create(
            fanNoteId: Long,
            pageNumber: Int,
            imageUrl: String
        ): FanNotePage {
            return FanNotePage(
                id = FanNotePageId(0L),
                fanNoteId = fanNoteId,
                pageNumber = pageNumber,
                imageUrl = imageUrl
            )
        }

        fun reconstitute(
            id: FanNotePageId,
            fanNoteId: Long,
            pageNumber: Int,
            imageUrl: String
        ): FanNotePage {
            return FanNotePage(
                id = id,
                fanNoteId = fanNoteId,
                pageNumber = pageNumber,
                imageUrl = imageUrl
            )
        }
    }

    fun updatePage(pageNumber: Int, imageUrl: String): FanNotePage {
        return FanNotePage(
            id = this.id,
            fanNoteId = this.fanNoteId,
            pageNumber = pageNumber,
            imageUrl = imageUrl
        )
    }
}
