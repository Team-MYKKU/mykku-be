package com.example.mykku.achievement.adapter.output.persistence.entity

import com.example.mykku.achievement.application.dto.RecordedActivity
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.common.domain.requirePersistedId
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
@Table(name = "activity_outbox")
class ActivityOutboxJpaEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @Column(name = "member_id", nullable = false)
    val memberId: Long,

    @Enumerated(EnumType.STRING)
    @Column(name = "activity_type", nullable = false, length = 50)
    val activityType: ActivityType,

    @Column(name = "attempts", nullable = false)
    val attempts: Int = 0,

    @Column(name = "created_at", nullable = false)
    val createdAt: LocalDateTime
) {
    fun toRecordedActivity(): RecordedActivity =
        RecordedActivity(requirePersistedId(id, "ActivityOutboxJpaEntity"), memberId, activityType)
}
