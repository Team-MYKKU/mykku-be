package com.example.mykku.fannote.application.dto

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.fannote.domain.entity.FanNote
import com.example.mykku.fannote.domain.entity.FanNotePage
import java.time.LocalDate

data class FanNoteListResult(
    val id: Long,
    val title: String,
    val subtitle: String?,
    val content: String?,
    val productionDate: LocalDate,
    val coverImageUrl: String?,
    val visibility: ContentVisibility
) {
    companion object {
        fun from(fanNote: FanNote): FanNoteListResult {
            return FanNoteListResult(
                id = fanNote.id.value,
                title = fanNote.title,
                subtitle = fanNote.subtitle,
                content = fanNote.content,
                productionDate = fanNote.productionDate,
                coverImageUrl = fanNote.coverImageUrl,
                visibility = fanNote.visibility
            )
        }
    }
}

data class FanNoteDetailResult(
    val id: Long,
    val title: String,
    val subtitle: String?,
    val content: String?,
    val productionDate: LocalDate,
    val coverImageUrl: String?,
    val pages: List<FanNotePageResult>,
    val visibility: ContentVisibility
) {
    companion object {
        fun from(fanNote: FanNote, pages: List<FanNotePage>): FanNoteDetailResult {
            return FanNoteDetailResult(
                id = fanNote.id.value,
                title = fanNote.title,
                subtitle = fanNote.subtitle,
                content = fanNote.content,
                productionDate = fanNote.productionDate,
                coverImageUrl = fanNote.coverImageUrl,
                pages = pages
                    .sortedBy { it.pageNumber }
                    .map { FanNotePageResult.from(it) },
                visibility = fanNote.visibility
            )
        }
    }
}

data class FanNotePageResult(
    val pageNumber: Int,
    val imageUrl: String
) {
    companion object {
        fun from(page: FanNotePage): FanNotePageResult {
            return FanNotePageResult(
                pageNumber = page.pageNumber,
                imageUrl = page.imageUrl
            )
        }
    }
}

data class FanNoteVisibilityResult(
    val id: Long,
    val visibility: ContentVisibility
)
