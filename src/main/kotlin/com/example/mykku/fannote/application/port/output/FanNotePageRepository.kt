package com.example.mykku.fannote.application.port.output

import com.example.mykku.fannote.domain.entity.FanNotePage
import com.example.mykku.fannote.domain.vo.FanNoteId

interface FanNotePageRepository {
    fun saveAll(pages: List<FanNotePage>): List<FanNotePage>
    fun findByFanNoteIdOrderByPageNumber(fanNoteId: FanNoteId): List<FanNotePage>
    fun deleteByFanNoteId(fanNoteId: FanNoteId)
}
