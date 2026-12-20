package com.example.mykku.notice.adapter.output.persistence

import com.example.mykku.notice.adapter.output.persistence.entity.NoticeJpaEntity
import com.example.mykku.notice.adapter.output.persistence.repository.NoticeJpaRepository
import com.example.mykku.notice.application.dto.AdminNoticeSummaryResult
import com.example.mykku.notice.application.dto.NoticeSummaryResult
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.domain.entity.Notice
import com.example.mykku.notice.domain.vo.NoticeId
import jakarta.persistence.EntityManager
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
class NoticeRepositoryAdapter(
    private val noticeJpaRepository: NoticeJpaRepository,
    private val entityManager: EntityManager
) : NoticeRepository {

    override fun save(notice: Notice): Notice {
        val saved = noticeJpaRepository.saveAndFlush(NoticeJpaEntity.fromDomain(notice))
        entityManager.refresh(saved)
        return saved.toDomain()
    }

    override fun findById(id: NoticeId): Notice? {
        return noticeJpaRepository.findById(id.value).orElse(null)?.toDomain()
    }

    override fun updateContent(
        id: NoticeId,
        title: String,
        content: String,
        isPinned: Boolean,
        now: LocalDateTime
    ): Int {
        return noticeJpaRepository.updateContent(id.value, title, content, isPinned, now)
    }

    override fun publish(id: NoticeId, now: LocalDateTime): Int {
        return noticeJpaRepository.publish(id.value, now)
    }

    override fun unpublish(id: NoticeId, now: LocalDateTime): Int {
        return noticeJpaRepository.unpublish(id.value, now)
    }

    override fun shareWithTesters(id: NoticeId, now: LocalDateTime): Int {
        return noticeJpaRepository.shareWithTesters(id.value, now)
    }

    override fun deleteById(id: NoticeId): Int {
        return noticeJpaRepository.deleteNotice(id.value)
    }

    override fun findAllForAdmin(pageable: Pageable): Page<AdminNoticeSummaryResult> {
        return noticeJpaRepository.findAllForAdmin(pageable)
    }

    override fun countVisiblePinned(now: LocalDateTime): Long {
        return noticeJpaRepository.countVisiblePinned(now)
    }

    override fun findVisible(now: LocalDateTime, pageable: Pageable): Page<NoticeSummaryResult> {
        return noticeJpaRepository.findVisible(now, pageable)
    }

    override fun findVisibleById(id: NoticeId, now: LocalDateTime): Notice? {
        return noticeJpaRepository.findVisibleById(id.value, now)?.toDomain()
    }

    override fun findVisibleToTesters(now: LocalDateTime, pageable: Pageable): Page<NoticeSummaryResult> {
        return noticeJpaRepository.findVisibleToTesters(now, pageable)
    }

    override fun findVisibleToTestersById(id: NoticeId, now: LocalDateTime): Notice? {
        return noticeJpaRepository.findVisibleToTestersById(id.value, now)?.toDomain()
    }
}
