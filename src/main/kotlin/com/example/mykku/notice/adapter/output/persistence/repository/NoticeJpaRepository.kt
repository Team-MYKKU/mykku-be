package com.example.mykku.notice.adapter.output.persistence.repository

import com.example.mykku.notice.adapter.output.persistence.entity.NoticeJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
interface NoticeJpaRepository : JpaRepository<NoticeJpaEntity, Long> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        """
        UPDATE NoticeJpaEntity n
        SET n.title = :title, n.content = :content, n.isPinned = :isPinned, n.updatedAt = :now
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
            n.updatedAt = :now
        WHERE n.id = :id
        """
    )
    fun publish(@Param("id") id: Long, @Param("now") now: LocalDateTime): Int

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        """
        UPDATE NoticeJpaEntity n
        SET n.status = com.example.mykku.notice.domain.vo.NoticeStatus.DRAFT, n.updatedAt = :now
        WHERE n.id = :id
        """
    )
    fun unpublish(@Param("id") id: Long, @Param("now") now: LocalDateTime): Int

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM NoticeJpaEntity n WHERE n.id = :id")
    fun deleteNotice(@Param("id") id: Long): Int
}
