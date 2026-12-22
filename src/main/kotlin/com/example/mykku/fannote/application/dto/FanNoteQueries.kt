package com.example.mykku.fannote.application.dto

import com.example.mykku.common.domain.vo.ViewerScope
import org.springframework.data.domain.Pageable

data class GetFanNoteListQuery(
    val pageable: Pageable,
    val scope: ViewerScope
)

data class GetFanNoteDetailQuery(
    val fanNoteId: Long,
    val memberPk: Long?,
    val scope: ViewerScope
)
