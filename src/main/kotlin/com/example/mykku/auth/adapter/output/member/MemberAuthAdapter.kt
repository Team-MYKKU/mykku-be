package com.example.mykku.auth.adapter.output.member

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.auth.application.dto.FindOrCreateResult
import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.auth.application.port.output.MemberAuthPort
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import org.springframework.stereotype.Component

@Component
class MemberAuthAdapter(
    private val memberRepository: MemberRepository,
    private val activityEventPublisher: ActivityEventPublisher
) : MemberAuthPort {

    override fun findOrCreate(memberInfo: OAuthMemberInfo): FindOrCreateResult {
        val existingMember = findBySocialAccount(memberInfo)

        if (existingMember != null) {
            return FindOrCreateResult(existingMember, isExistingUser = true)
        }

        val newMember = createMember(memberInfo)
        activityEventPublisher.publish(ActivityEvent(newMember.id.value, ActivityType.FIRST_LOGIN))
        return FindOrCreateResult(newMember, isExistingUser = false)
    }

    override fun findBySocialAccount(memberInfo: OAuthMemberInfo): Member? {
        return memberRepository.findByProviderAndSocialId(memberInfo.provider, memberInfo.socialId)
    }

    override fun findById(memberPk: Long): Member? {
        return memberRepository.findById(MemberPk(memberPk))
    }

    private fun createMember(memberInfo: OAuthMemberInfo): Member {
        val member = Member.createSocialMember(
            profileImage = memberInfo.profileImage,
            provider = memberInfo.provider,
            socialId = memberInfo.socialId,
            email = memberInfo.email
        )

        return memberRepository.save(member)
    }
}
