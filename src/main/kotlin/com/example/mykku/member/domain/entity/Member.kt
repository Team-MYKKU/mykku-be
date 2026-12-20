package com.example.mykku.member.domain.entity

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.time.DomainClock
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberException
import com.example.mykku.member.policy.MemberLimits
import java.time.LocalDateTime

class Member private constructor(
    val id: MemberPk,
    memberId: String?,
    nickname: String?,
    roleId: Long?,
    profileImage: String,
    val provider: SocialProvider?,
    val socialId: String?,
    val email: String,
    password: String?,
    emailVerified: Boolean,
    val createdAt: LocalDateTime,
    val isTester: Boolean
) {
    var memberId: String? = memberId
        private set

    var nickname: String? = nickname
        private set

    val roleId: Long? = roleId

    var profileImage: String = profileImage
        private set

    var password: String? = password
        private set

    val emailVerified: Boolean = emailVerified

    val isProfileComplete: Boolean
        get() = isProfileComplete(memberId, nickname)

    val hasPlaceholderEmail: Boolean
        get() = socialId != null && provider?.placeholderEmail(socialId) == email

    fun viewerScope(): ViewerScope = ViewerScope.of(isTester)

    fun requireProfileCompleted() {
        if (!isProfileComplete) {
            throw MemberException.profileNotCompleted()
        }
    }

    companion object {
        fun isProfileComplete(memberId: String?, nickname: String?): Boolean = memberId != null && nickname != null
        const val VALID_NICKNAME_REGEX = "^[가-힣a-zA-Z0-9\\s]+$"
        val VALID_NICKNAME_PATTERN = Regex(VALID_NICKNAME_REGEX)

        val VALID_MEMBER_ID_PATTERN = Regex("^[a-zA-Z0-9]+$")

        fun validateMemberId(memberId: String) {
            if (memberId.isBlank()) {
                throw MemberException.memberIdEmpty()
            }
            if (memberId.length > MemberLimits.MEMBER_ID_MAX_LENGTH) {
                throw MemberException.memberIdTooLong()
            }
            if (!VALID_MEMBER_ID_PATTERN.matches(memberId)) {
                throw MemberException.memberIdInvalidFormat()
            }
        }

        fun createEmailMember(
            email: String,
            password: String,
            profileImage: String = ""
        ): Member {
            val now = DomainClock.now()
            return Member(
                id = MemberPk(0),
                memberId = null,
                nickname = null,
                roleId = null,
                profileImage = profileImage,
                provider = SocialProvider.EMAIL,
                socialId = null,
                email = email,
                password = password,
                emailVerified = false,
                createdAt = now,
                isTester = false
            )
        }

        fun createSocialMember(
            profileImage: String,
            provider: SocialProvider,
            socialId: String,
            email: String
        ): Member {
            val now = DomainClock.now()
            return Member(
                id = MemberPk(0),
                memberId = null,
                nickname = null,
                roleId = null,
                profileImage = profileImage,
                provider = provider,
                socialId = socialId,
                email = email,
                password = null,
                emailVerified = true,
                createdAt = now,
                isTester = false
            )
        }

        fun reconstitute(
            id: Long,
            memberId: String?,
            nickname: String?,
            roleId: Long?,
            profileImage: String,
            provider: SocialProvider?,
            socialId: String?,
            email: String,
            password: String?,
            emailVerified: Boolean,
            createdAt: LocalDateTime,
            isTester: Boolean = false
        ): Member {
            return Member(
                id = MemberPk.of(id),
                memberId = memberId,
                nickname = nickname,
                roleId = roleId,
                profileImage = profileImage,
                provider = provider,
                socialId = socialId,
                email = email,
                password = password,
                emailVerified = emailVerified,
                createdAt = createdAt,
                isTester = isTester
            )
        }

        private fun validateNickname(nickname: String) {
            if (nickname.length > MemberLimits.NICKNAME_MAX_LENGTH) {
                throw MemberException.memberNicknameTooLong()
            }
            if (!VALID_NICKNAME_PATTERN.matches(nickname)) {
                throw MemberException.memberNicknameInvalidFormat()
            }
        }
    }

    fun setupProfile(newMemberId: String, newNickname: String) {
        validateMemberId(newMemberId)
        validateNickname(newNickname)
        this.memberId = newMemberId
        this.nickname = newNickname
    }

    fun changeMemberId(newMemberId: String) {
        validateMemberId(newMemberId)
        this.memberId = newMemberId
    }

    fun updateProfile(newNickname: String?, newProfileImage: String?) {
        newNickname?.let {
            validateNickname(it)
            this.nickname = it
        }
        newProfileImage?.let {
            this.profileImage = it
        }
    }

    fun changePassword(newEncodedPassword: String) {
        this.password = newEncodedPassword
    }
}
