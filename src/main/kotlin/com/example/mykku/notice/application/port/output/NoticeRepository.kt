package com.example.mykku.notice.application.port.output

import com.example.mykku.notice.application.dto.AdminNoticeSummaryResult
import com.example.mykku.notice.application.dto.NoticeSummaryResult
import com.example.mykku.notice.domain.entity.Notice
import com.example.mykku.notice.domain.vo.NoticeId
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import java.time.LocalDateTime

interface NoticeRepository {
    fun save(notice: Notice): Notice
    fun findById(id: NoticeId): Notice?
    fun updateContent(id: NoticeId, title: String, content: String, isPinned: Boolean, now: LocalDateTime): Int
    fun publish(id: NoticeId, now: LocalDateTime): Int
    fun unpublish(id: NoticeId, now: LocalDateTime): Int
    fun shareWithTesters(id: NoticeId, now: LocalDateTime): Int
    fun deleteById(id: NoticeId): Int
    fun findAllForAdmin(pageable: Pageable): Page<AdminNoticeSummaryResult>
    fun countVisiblePinned(now: LocalDateTime): Long
    fun findVisible(now: LocalDateTime, pageable: Pageable): Page<NoticeSummaryResult>
    fun findVisibleById(id: NoticeId, now: LocalDateTime): Notice?
    fun findVisibleToTesters(now: LocalDateTime, pageable: Pageable): Page<NoticeSummaryResult>
    fun findVisibleToTestersById(id: NoticeId, now: LocalDateTime): Notice?
}
