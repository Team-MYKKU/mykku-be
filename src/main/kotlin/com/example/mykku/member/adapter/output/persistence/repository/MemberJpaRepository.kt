package com.example.mykku.member.adapter.output.persistence.repository

import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.application.dto.MemberIdentityItem
import com.example.mykku.member.domain.vo.SocialProvider
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
interface MemberJpaRepository : JpaRepository<MemberJpaEntity, Long> {
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = "UPDATE member SET role_id = :roleId, updated_at = :now WHERE id = :memberId",
        nativeQuery = true
    )
    fun assignRole(memberId: Long, roleId: Long, now: LocalDateTime)

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = "UPDATE member SET role_id = :roleId, updated_at = :now WHERE id = :memberId AND role_id IS NULL",
        nativeQuery = true
    )
    fun assignRoleIfAbsent(memberId: Long, roleId: Long, now: LocalDateTime): Int

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = "UPDATE member SET is_tester = :isTester, updated_at = :now WHERE id = :memberId",
        nativeQuery = true
    )
    fun updateTester(memberId: Long, isTester: Boolean, now: LocalDateTime): Int

    fun findAllByIsTesterTrueOrderByIdAsc(pageable: Pageable): List<MemberJpaEntity>

    @Query("SELECT m.role.id FROM MemberJpaEntity m WHERE m.id = :id")
    fun findRoleIdById(@Param("id") id: Long): Long?

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM member WHERE id = :id", nativeQuery = true)
    fun deleteMemberById(@Param("id") id: Long): Int

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE MemberJpaEntity m SET m.password = :password, m.updatedAt = :updatedAt WHERE m.id = :memberId")
    fun updatePassword(
        @Param("memberId") memberId: Long,
        @Param("password") password: String,
        @Param("updatedAt") updatedAt: LocalDateTime
    ): Int

    fun existsByNickname(nickname: String): Boolean
    fun existsByEmail(email: String): Boolean
    fun findByEmail(email: String): MemberJpaEntity?
    fun findAllByEmailOrderByIdAsc(email: String): List<MemberJpaEntity>
    fun existsByRoleId(roleId: Long): Boolean
    fun existsByMemberId(memberId: String): Boolean
    fun existsByMemberIdAndIdNot(memberId: String, id: Long): Boolean
    fun findByMemberId(memberId: String): MemberJpaEntity?
    fun findAllByMemberIdIn(memberIds: Collection<String>): List<MemberJpaEntity>

    @Query(
        "SELECT new com.example.mykku.member.application.dto.MemberIdentityItem(m.id, m.memberId, m.nickname) " +
            "FROM MemberJpaEntity m WHERE m.id IN :ids"
    )
    fun findIdentitiesByIdIn(@Param("ids") ids: Collection<Long>): List<MemberIdentityItem>

    fun findByProviderAndSocialId(provider: SocialProvider, socialId: String): MemberJpaEntity?
    fun findAllByOrderByCreatedAtDescIdDesc(pageable: Pageable): Page<MemberJpaEntity>
    fun findByMemberIdContainingOrNicknameContainingOrEmailContainingOrderByCreatedAtDescIdDesc(
        memberId: String,
        nickname: String,
        email: String,
        pageable: Pageable
    ): Page<MemberJpaEntity>
}
