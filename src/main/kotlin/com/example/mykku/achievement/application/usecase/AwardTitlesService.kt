package com.example.mykku.achievement.application.usecase

import com.example.mykku.achievement.application.port.input.AwardTitlesUseCase
import com.example.mykku.achievement.application.port.output.MemberActivityCountRepository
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
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

@Service
class AwardTitlesService(
    private val memberActivityCountRepository: MemberActivityCountRepository,
    private val memberRoleRepository: MemberRoleRepository,
    private val roleRepository: RoleRepository,
    private val memberRepository: MemberRepository
) : AwardTitlesUseCase {

    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    override fun handleActivity(memberId: Long, activityType: ActivityType) {
        val newCount = memberActivityCountRepository.incrementAndGet(memberId, activityType)
        val reached = TitleThreshold.forActivity(activityType).filter { it.threshold <= newCount }
        if (reached.isEmpty()) return

        val rolesByName = roleRepository.findByNames(reached.map { it.roleName }).associateBy { it.name }
        val heldRoleIds = memberRoleRepository.findByMemberId(memberId).map { it.roleId }.toSet()
        reached.forEach { awardIfMissing(memberId, rolesByName[it.roleName], it.roleName, heldRoleIds) }
    }

    private fun awardIfMissing(memberId: Long, matched: Role?, roleName: String, heldRoleIds: Set<RoleId>) {
        val role = matched ?: roleRepository.findByName(roleName)
        if (role == null) {
            log.warn("칭호 role을 찾을 수 없습니다: {}", roleName)
            return
        }
        if (role.id in heldRoleIds) return
        if (!memberRoleRepository.saveIfAbsent(memberId, role.id)) return

        memberRepository.assignRoleIfAbsent(MemberPk.of(memberId), role.id.value)
    }
}
