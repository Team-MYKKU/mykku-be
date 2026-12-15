package com.example.mykku.notice.application.usecase

import com.example.mykku.notice.domain.entity.Notice
import com.example.mykku.notice.domain.vo.NoticeId
import com.example.mykku.notice.domain.vo.NoticeStatus
import java.time.Instant
import java.time.LocalDateTime

object NoticeUseCaseFixtures {
    const val NOTICE_ID = 12L
    val ID = NoticeId(NOTICE_ID)
    val INSTANT: Instant = Instant.parse("2026-12-13T01:02:03.123456789Z")
    val KST_MICROS: LocalDateTime = LocalDateTime.parse("2026-12-13T10:02:03.123456")
    val CREATED_AT: LocalDateTime = LocalDateTime.parse("2026-12-01T09:00:00.000001")

    fun stored(
        status: NoticeStatus = NoticeStatus.PUBLISHED,
        publishedAt: LocalDateTime? = CREATED_AT,
        updatedAt: LocalDateTime = KST_MICROS
    ): Notice = Notice.reconstitute(ID, "제목", "본문", true, status, publishedAt, CREATED_AT, updatedAt)
}
