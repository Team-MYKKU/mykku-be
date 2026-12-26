package com.example.mykku

import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.adapter.output.persistence.repository.BoardJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.role.adapter.output.persistence.entity.MemberRoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import com.example.mykku.role.adapter.output.persistence.repository.RoleJpaRepository
import com.example.mykku.role.domain.entity.MemberRole
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.atomic.AtomicLong

abstract class BaseFixtureTest {

    @Autowired
    protected lateinit var memberJpaRepository: MemberJpaRepository

    @Autowired
    protected lateinit var boardJpaRepository: BoardJpaRepository

    @Autowired
    protected lateinit var roleJpaRepository: RoleJpaRepository

    @Autowired
    private lateinit var fixtureMemberRoleJpaRepository: MemberRoleJpaRepository

    @Autowired
    private lateinit var fixtureMemberRepository: MemberRepository

    @Autowired
    private lateinit var fixtureTransactionTemplate: TransactionTemplate

    protected fun markTester(memberPk: Long) {
        fixtureTransactionTemplate.executeWithoutResult {
            val updated = fixtureMemberRepository.updateTester(MemberPk.of(memberPk), true)
            check(updated) { "테스터로 지정할 회원이 없습니다: $memberPk" }
        }
    }

    protected fun saveMemberRole(memberId: Long, role: RoleJpaEntity): MemberRole =
        fixtureMemberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = memberId, role = role)).toDomain()

    protected fun createAndSaveMember(
        memberId: String? = "testmember",
        nickname: String = "테스트유저",
        email: String = "test@example.com",
        socialId: String = nextFixtureSocialId(),
        provider: SocialProvider = SocialProvider.GOOGLE,
        role: RoleJpaEntity? = null,
        profileImage: String = ""
    ): MemberJpaEntity {
        val member = MemberJpaEntity(
            memberId = memberId,
            nickname = nickname,
            email = email,
            socialId = socialId,
            provider = provider,
            role = role,
            profileImage = profileImage
        )
        return memberJpaRepository.save(member)
    }

    protected fun createAndSaveEmailMember(
        email: String,
        password: String,
        memberId: String? = null,
        nickname: String? = null,
        role: RoleJpaEntity? = null
    ): MemberJpaEntity {
        val member = MemberJpaEntity(
            memberId = memberId,
            nickname = nickname,
            role = role,
            profileImage = "",
            provider = SocialProvider.EMAIL,
            socialId = null,
            email = email,
            password = password
        )
        return memberJpaRepository.save(member)
    }

    private fun nextFixtureSocialId(): String = "fixture-social-${FIXTURE_SOCIAL_IDS.getAndIncrement()}"

    protected fun createAndSaveBoard(
        title: String = "테스트 게시판",
        logo: String = "test_logo.png"
    ): BoardJpaEntity {
        val board = BoardJpaEntity(
            title = title,
            logo = logo
        )
        return boardJpaRepository.save(board)
    }

    private companion object {
        val FIXTURE_SOCIAL_IDS = AtomicLong(1)
    }
}
