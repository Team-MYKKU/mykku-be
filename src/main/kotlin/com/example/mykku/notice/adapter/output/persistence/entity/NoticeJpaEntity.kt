package com.example.mykku.notice.adapter.output.persistence.entity

import com.example.mykku.common.adapter.persistence.BaseJpaEntity
import com.example.mykku.notice.domain.entity.Notice
import com.example.mykku.notice.domain.vo.NoticeId
import com.example.mykku.notice.domain.vo.NoticeStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.LocalDateTime

@Entity
@Table(name = "notice")
class NoticeJpaEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @Column(name = "title", nullable = false, length = Notice.TITLE_MAX_LENGTH)
    val title: String,

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    val content: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    val status: NoticeStatus,

    @Column(name = "is_pinned", nullable = false)
    val isPinned: Boolean,

    @Column(name = "published_at")
    val publishedAt: LocalDateTime?
) : BaseJpaEntity() {

    fun toDomain(): Notice {
        return Notice.reconstitute(
            id = NoticeId.of(id!!),
            title = title,
            content = content,
            isPinned = isPinned,
            status = status,
            publishedAt = publishedAt,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    companion object {
        fun fromDomain(notice: Notice): NoticeJpaEntity {
            return NoticeJpaEntity(
                id = if (notice.id.value == 0L) null else notice.id.value,
                title = notice.title,
                content = notice.content,
                status = notice.status,
                isPinned = notice.isPinned,
                publishedAt = notice.publishedAt
            )
        }
    }
}
