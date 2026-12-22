package com.example.mykku.member.adapter.output.persistence.entity

import com.example.mykku.common.adapter.persistence.BaseJpaEntity
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.DynamicUpdate

@Entity
@DynamicUpdate
@Table(name = "member")
class MemberJpaEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0,

    @Column(name = "member_id", unique = true, nullable = true, length = 16)
    var memberId: String?,

    @Column(name = "nickname")
    var nickname: String?,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "role_id", updatable = false)
    val role: RoleJpaEntity? = null,

    @Column(name = "profile_image")
    var profileImage: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "provider")
    val provider: SocialProvider?,

    @Column(name = "social_id")
    val socialId: String?,

    @Column(name = "email")
    val email: String,

    @Column(name = "password")
    var password: String? = null,

    @Column(name = "email_verified")
    var emailVerified: Boolean = false,

    @Column(name = "is_tester", insertable = false, updatable = false)
    val isTester: Boolean = false
) : BaseJpaEntity() {

    fun toDomain(): Member {
        return Member.reconstitute(
            id = this.id,
            memberId = this.memberId,
            nickname = this.nickname,
            roleId = this.role?.id,
            profileImage = this.profileImage,
            provider = this.provider,
            socialId = this.socialId,
            email = this.email,
            password = this.password,
            emailVerified = this.emailVerified,
            createdAt = this.createdAt,
            isTester = this.isTester
        )
    }

    fun updateFromDomain(member: Member) {
        this.memberId = member.memberId
        this.nickname = member.nickname
        this.profileImage = member.profileImage
        this.password = member.password
        this.emailVerified = member.emailVerified
    }

    companion object {
        fun fromDomain(member: Member, role: RoleJpaEntity? = null): MemberJpaEntity {
            return MemberJpaEntity(
                id = member.id.value,
                memberId = member.memberId,
                nickname = member.nickname,
                role = role,
                profileImage = member.profileImage,
                provider = member.provider,
                socialId = member.socialId,
                email = member.email,
                password = member.password,
                emailVerified = member.emailVerified
            )
        }
    }
}
