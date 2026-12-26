package com.example.mykku.email

import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import org.springframework.dao.IncorrectResultSizeDataAccessException
import java.util.Locale

class SameEmailMembers(requestedEmail: String, membersByIdAscending: List<Member>) {

    private val byPreference: List<Member> =
        sameMailbox(requestedEmail, membersByIdAscending).sortedBy { it.provider != SocialProvider.EMAIL }

    fun loginTarget(passwordMatches: (Member) -> Boolean): Member? =
        byPreference.firstOrNull { !it.hasPlaceholderEmail && passwordMatches(it) }

    fun passwordResetTarget(): Member? = byPreference.firstOrNull { !it.hasPlaceholderEmail }

    fun temporaryPasswordTarget(): Member? =
        byPreference.firstOrNull { !it.hasPlaceholderEmail } ?: byPreference.firstOrNull()

    private companion object {
        const val NO_SAME_MAILBOX = "같은 이메일 회원 중 요청 주소와 같은 메일함의 회원이 없습니다"

        fun sameMailbox(requestedEmail: String, members: List<Member>): List<Member> {
            if (members.size < 2) return members
            val mailbox = requestedEmail.lowercase(Locale.ROOT)
            return members.filter { it.email.lowercase(Locale.ROOT) == mailbox }
                .ifEmpty { throw IncorrectResultSizeDataAccessException(NO_SAME_MAILBOX, 1, members.size) }
        }
    }
}
