package com.example.mykku.achievement.adapter.output.persistence

import com.example.mykku.achievement.adapter.output.persistence.repository.MemberActivityCountJpaRepository
import com.example.mykku.achievement.application.port.output.MemberActivityCountRepository
import com.example.mykku.achievement.domain.vo.ActivityType
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.LocalDateTime
@Component
class MemberActivityCountRepositoryAdapter(
    private val clock: Clock,
    private val jpaRepository: MemberActivityCountJpaRepository
) : MemberActivityCountRepository {

    override fun incrementAndGet(memberPk: Long, activityType: ActivityType): Long {
        jpaRepository.upsertIncrement(memberPk, activityType.name, LocalDateTime.now(clock))
        return jpaRepository.findByMemberIdAndActivityType(memberPk, activityType)?.count
            ?: error("member_activity_count row missing after upsert: memberId=$memberPk, activityType=$activityType")
    }
}
