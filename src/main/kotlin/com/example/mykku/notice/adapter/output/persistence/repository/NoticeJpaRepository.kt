package com.example.mykku.notice.adapter.output.persistence.repository

import com.example.mykku.notice.adapter.output.persistence.entity.NoticeJpaEntity
import com.example.mykku.notice.application.dto.AdminNoticeSummaryResult
import com.example.mykku.notice.application.dto.NoticeSummaryResult
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

private const val VISIBLE_TO_TESTERS = """
    (n.status = com.example.mykku.notice.domain.vo.NoticeStatus.PUBLISHED AND n.publishedAt <= :now)
    OR (n.status = com.example.mykku.notice.domain.vo.NoticeStatus.TESTER_ONLY
        AND (n.publishedAt IS NULL OR n.publishedAt <= :now))
"""

@Repository
interface NoticeJpaRepository : JpaRepository<NoticeJpaEntity, Long> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        """
        UPDATE NoticeJpaEntity n
        SET n.title = :title, n.content = :content, n.isPinned = :isPinned,
            n.updatedAt = GREATEST(n.updatedAt, :now)
        WHERE n.id = :id
        """
    )
    fun updateContent(
        @Param("id") id: Long,
        @Param("title") title: String,
        @Param("content") content: String,
        @Param("isPinned") isPinned: Boolean,
        @Param("now") now: LocalDateTime
    ): Int

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        """
        UPDATE NoticeJpaEntity n
        SET n.status = com.example.mykku.notice.domain.vo.NoticeStatus.PUBLISHED,
            n.publishedAt = COALESCE(n.publishedAt, :now),
            n.updatedAt = GREATEST(n.updatedAt, :now)
        WHERE n.id = :id
        """
    )
    fun publish(@Param("id") id: Long, @Param("now") now: LocalDateTime): Int

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        """
        UPDATE NoticeJpaEntity n
        SET n.status = com.example.mykku.notice.domain.vo.NoticeStatus.DRAFT,
            n.updatedAt = GREATEST(n.updatedAt, :now)
        WHERE n.id = :id
        """
    )
    fun unpublish(@Param("id") id: Long, @Param("now") now: LocalDateTime): Int

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        """
        UPDATE NoticeJpaEntity n
        SET n.status = com.example.mykku.notice.domain.vo.NoticeStatus.TESTER_ONLY,
            n.updatedAt = GREATEST(n.updatedAt, :now)
        WHERE n.id = :id
        """
    )
    fun shareWithTesters(@Param("id") id: Long, @Param("now") now: LocalDateTime): Int

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM NoticeJpaEntity n WHERE n.id = :id")
    fun deleteNotice(@Param("id") id: Long): Int

    // 목록은 본문(content, 최대 10,000자)을 읽지 않는다.
    @Query(
        value = """
        SELECT new com.example.mykku.notice.application.dto.AdminNoticeSummaryResult(
            n.id, n.title, n.status, n.isPinned, n.publishedAt, n.createdAt
        )
        FROM NoticeJpaEntity n ORDER BY n.id DESC
        """,
        countQuery = "SELECT COUNT(n) FROM NoticeJpaEntity n"
    )
    fun findAllForAdmin(pageable: Pageable): Page<AdminNoticeSummaryResult>

    @Query(
        """
        SELECT COUNT(n) FROM NoticeJpaEntity n
        WHERE n.status = com.example.mykku.notice.domain.vo.NoticeStatus.PUBLISHED
          AND n.publishedAt <= :now
          AND n.isPinned = true
        """
    )
    fun countVisiblePinned(@Param("now") now: LocalDateTime): Long

    @Query(
        value = """
        SELECT new com.example.mykku.notice.application.dto.NoticeSummaryResult(
            n.id, n.title, n.isPinned, n.publishedAt
        )
        FROM NoticeJpaEntity n
        WHERE n.status = com.example.mykku.notice.domain.vo.NoticeStatus.PUBLISHED
          AND n.publishedAt <= :now
        ORDER BY n.isPinned DESC, n.publishedAt DESC, n.id DESC
        """,
        countQuery = """
        SELECT COUNT(n) FROM NoticeJpaEntity n
        WHERE n.status = com.example.mykku.notice.domain.vo.NoticeStatus.PUBLISHED
          AND n.publishedAt <= :now
        """
    )
    fun findVisible(@Param("now") now: LocalDateTime, pageable: Pageable): Page<NoticeSummaryResult>

    @Query(
        """
        SELECT n FROM NoticeJpaEntity n
        WHERE n.id = :id
          AND n.status = com.example.mykku.notice.domain.vo.NoticeStatus.PUBLISHED
          AND n.publishedAt <= :now
        """
    )
    fun findVisibleById(@Param("id") id: Long, @Param("now") now: LocalDateTime): NoticeJpaEntity?

    @Query(
        value = """
        SELECT new com.example.mykku.notice.application.dto.NoticeSummaryResult(
            n.id, n.title, n.isPinned, COALESCE(n.publishedAt, n.createdAt)
        )
        FROM NoticeJpaEntity n
        WHERE $VISIBLE_TO_TESTERS
        ORDER BY n.isPinned DESC, COALESCE(n.publishedAt, n.createdAt) DESC, n.id DESC
        """,
        countQuery = "SELECT COUNT(n) FROM NoticeJpaEntity n WHERE $VISIBLE_TO_TESTERS"
    )
    fun findVisibleToTesters(@Param("now") now: LocalDateTime, pageable: Pageable): Page<NoticeSummaryResult>

    @Query("SELECT n FROM NoticeJpaEntity n WHERE n.id = :id AND ($VISIBLE_TO_TESTERS)")
    fun findVisibleToTestersById(@Param("id") id: Long, @Param("now") now: LocalDateTime): NoticeJpaEntity?
}
