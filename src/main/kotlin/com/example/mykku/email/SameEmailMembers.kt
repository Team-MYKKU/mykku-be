package com.example.mykku.email

import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider

class SameEmailMembers(membersByIdAscending: List<Member>) {

    private val byPreference: List<Member> =
        membersByIdAscending.sortedBy { it.provider != SocialProvider.EMAIL }

    fun loginTarget(passwordMatches: (Member) -> Boolean): Member? =
        byPreference.firstOrNull { !it.hasPlaceholderEmail && passwordMatches(it) }

    fun passwordResetTarget(): Member? = byPreference.firstOrNull { !it.hasPlaceholderEmail }

    fun temporaryPasswordTarget(): Member? =
        byPreference.firstOrNull { !it.hasPlaceholderEmail } ?: byPreference.firstOrNull()
}
