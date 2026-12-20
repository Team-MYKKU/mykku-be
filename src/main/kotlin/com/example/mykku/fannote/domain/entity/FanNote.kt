package com.example.mykku.fannote.domain.entity

import com.example.mykku.common.domain.TextColumnPolicy
import com.example.mykku.fannote.domain.vo.FanNoteId
import java.time.LocalDate

class FanNote private constructor(
    val id: FanNoteId,
    val title: String,
    val subtitle: String?,
    val content: String?,
    val productionDate: LocalDate,
    val coverImageUrl: String?
) {
    companion object {
        fun create(
            title: String,
            subtitle: String?,
            content: String?,
            productionDate: LocalDate,
            coverImageUrl: String?
        ): FanNote {
            TextColumnPolicy.requireWithinMaxBytes(content, "내용")
            return FanNote(
                id = FanNoteId(0L),
                title = title,
                subtitle = subtitle,
                content = content,
                productionDate = productionDate,
                coverImageUrl = coverImageUrl
            )
        }

        fun reconstitute(
            id: FanNoteId,
            title: String,
            subtitle: String?,
            content: String?,
            productionDate: LocalDate,
            coverImageUrl: String?
        ): FanNote {
            return FanNote(
                id = id,
                title = title,
                subtitle = subtitle,
                content = content,
                productionDate = productionDate,
                coverImageUrl = coverImageUrl
            )
        }
    }

    fun updateInfo(
        title: String,
        subtitle: String?,
        content: String?,
        productionDate: LocalDate,
        coverImageUrl: String?
    ): FanNote {
        TextColumnPolicy.requireWithinMaxBytes(content, "내용")
        return FanNote(
            id = this.id,
            title = title,
            subtitle = subtitle,
            content = content,
            productionDate = productionDate,
            coverImageUrl = coverImageUrl
        )
    }
}
