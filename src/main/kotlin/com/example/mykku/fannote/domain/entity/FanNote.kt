package com.example.mykku.fannote.domain.entity

import com.example.mykku.common.domain.TextColumnPolicy
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.fannote.domain.vo.FanNoteId
import com.example.mykku.fannote.exception.FanNoteException
import java.time.LocalDate

class FanNote private constructor(
    val id: FanNoteId,
    val title: String,
    val subtitle: String?,
    val content: String?,
    val productionDate: LocalDate,
    val coverImageUrl: String?,
    val visibility: ContentVisibility
) {
    companion object {
        fun create(
            title: String,
            subtitle: String?,
            content: String?,
            productionDate: LocalDate,
            coverImageUrl: String?,
            visibility: ContentVisibility
        ): FanNote {
            TextColumnPolicy.requireWithinMaxBytes(content, "내용")
            return FanNote(
                id = FanNoteId(0L),
                title = title,
                subtitle = subtitle,
                content = content,
                productionDate = productionDate,
                coverImageUrl = coverImageUrl,
                visibility = visibility
            )
        }

        fun reconstitute(
            id: FanNoteId,
            title: String,
            subtitle: String?,
            content: String?,
            productionDate: LocalDate,
            coverImageUrl: String?,
            visibility: ContentVisibility
        ): FanNote {
            return FanNote(
                id = id,
                title = title,
                subtitle = subtitle,
                content = content,
                productionDate = productionDate,
                coverImageUrl = coverImageUrl,
                visibility = visibility
            )
        }
    }

    fun requireVisibleTo(scope: ViewerScope) {
        if (!scope.canSee(visibility)) throw FanNoteException.fanNoteNotFound()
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
            coverImageUrl = coverImageUrl,
            visibility = this.visibility
        )
    }
}
