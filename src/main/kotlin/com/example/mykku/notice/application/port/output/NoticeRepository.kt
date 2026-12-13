package com.example.mykku.notice.application.port.output

import com.example.mykku.notice.domain.entity.Notice
import com.example.mykku.notice.domain.vo.NoticeId
import java.time.LocalDateTime

interface NoticeRepository {
    fun save(notice: Notice): Notice
    fun findById(id: NoticeId): Notice?
    fun updateContent(id: NoticeId, title: String, content: String, isPinned: Boolean, now: LocalDateTime): Int
    fun publish(id: NoticeId, now: LocalDateTime): Int
    fun unpublish(id: NoticeId, now: LocalDateTime): Int
    fun deleteById(id: NoticeId): Int
}
