package com.example.mykku.achievement.application.usecase

import com.example.mykku.achievement.application.dto.RecordedActivity
import com.example.mykku.achievement.application.port.input.AwardTitlesUseCase
import com.example.mykku.achievement.application.port.output.ActivityOutboxRepository
import com.example.mykku.achievement.application.port.output.MemberActivityCountRepository
import com.example.mykku.achievement.config.ActivityOutboxProperties
import com.example.mykku.achievement.domain.TitleThreshold
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.role.application.port.output.MemberRoleRepository
import com.example.mykku.role.application.port.output.RoleRepository
import com.example.mykku.role.domain.entity.Role
import com.example.mykku.role.domain.vo.RoleId
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

@Service
class AwardTitlesUseCaseImpl(
    private val memberActivityCountRepository: MemberActivityCountRepository,
    private val memberRoleRepository: MemberRoleRepository,
    private val roleRepository: RoleRepository,
    private val memberRepository: MemberRepository,
    private val activityOutboxRepository: ActivityOutboxRepository,
    private val activityOutboxProperties: ActivityOutboxProperties
) : AwardTitlesUseCase {

    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    override fun handleActivity(memberPk: Long, activityType: ActivityType) {
        award(memberPk, activityType)
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
    override fun handleRecordedActivity(activity: RecordedActivity): Boolean {
        val maxAttempts = activityOutboxProperties.effectiveMaxAttempts()
        if (!activityOutboxRepository.deleteRetryable(activity.id, maxAttempts)) return false
        award(activity.memberPk, activity.activityType)
        return true
    }

    private fun award(memberPk: Long, activityType: ActivityType) {
        val newCount = memberActivityCountRepository.incrementAndGet(memberPk, activityType)
        val reached = TitleThreshold.forActivity(activityType).filter { it.threshold <= newCount }
        if (reached.isEmpty()) return

        val candidates = candidateRoles(reached.map { it.roleName })
        val heldRoleIds = memberRoleRepository.findHeldRoleIds(memberPk, candidates.mapNotNull { it.second?.id })
        candidates.forEach { (roleName, role) -> awardIfMissing(memberPk, role, roleName, heldRoleIds) }
    }

    private fun candidateRoles(roleNames: List<String>): List<Pair<String, Role?>> {
        val rolesByName = roleRepository.findByNames(roleNames).associateBy { it.name }
        return roleNames.map { it to (rolesByName[it] ?: roleRepository.findByName(it)) }
    }

    private fun awardIfMissing(memberPk: Long, role: Role?, roleName: String, heldRoleIds: Set<RoleId>) {
        if (role == null) {
            log.warn("칭호 role을 찾을 수 없습니다: {}", roleName)
            return
        }
        if (role.id in heldRoleIds) return
        if (!memberRoleRepository.saveIfAbsent(memberPk, role.id)) return

        memberRepository.assignRoleIfAbsent(MemberPk.of(memberPk), role.id.value)
    }
}
