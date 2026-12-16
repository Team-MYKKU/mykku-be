package com.example.mykku.role.adapter.output.persistence.repository

import com.example.mykku.role.adapter.output.persistence.entity.MemberRoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
interface MemberRoleJpaRepository : JpaRepository<MemberRoleJpaEntity, Long> {
    fun findByMemberId(memberId: Long): List<MemberRoleJpaEntity>
    fun findByMemberIdAndRoleId(memberId: Long, roleId: Long): MemberRoleJpaEntity?
    fun existsByRole(role: RoleJpaEntity): Boolean
    fun existsByRoleId(roleId: Long): Boolean

    @Query("SELECT mr.role.id FROM MemberRoleJpaEntity mr WHERE mr.memberId = :memberId AND mr.role.id IN :roleIds")
    fun findRoleIdsByMemberIdAndRoleIdIn(
        @Param("memberId") memberId: Long,
        @Param("roleIds") roleIds: Collection<Long>
    ): List<Long>

    @Query("SELECT mr FROM MemberRoleJpaEntity mr JOIN FETCH mr.role WHERE mr.memberId = :memberId")
    fun findByMemberIdWithRole(memberId: Long): List<MemberRoleJpaEntity>

    /**
     * 새로 넣으면 1, 이미 있으면 2를 돌려준다.
     * Connector/J 기본값(useAffectedRows=false)은 값이 그대로인 중복 행도 1로 센다. 그래서 중복일 때 updated_at이
     * 반드시 바뀌도록 이전 값 + 1µs와 now 중 큰 값을 쓴다. 시계가 멈춰 있거나 뒤로 가도 결과가 갈리지 않는다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
            INSERT INTO member_role (member_id, role_id, created_at, updated_at)
            VALUES (:memberId, :roleId, :now, :now)
            ON DUPLICATE KEY UPDATE
                updated_at = GREATEST(updated_at + INTERVAL 1 MICROSECOND, CAST(:now AS DATETIME(6)))
        """,
        nativeQuery = true
    )
    fun insertIfAbsent(memberId: Long, roleId: Long, now: LocalDateTime): Int

    @Query(
        """
        SELECT mr FROM MemberRoleJpaEntity mr JOIN FETCH mr.role
        WHERE mr.memberId = :memberId AND mr.checkedAt IS NULL
        ORDER BY mr.id
        """
    )
    fun findUncheckedByMemberIdWithRole(@Param("memberId") memberId: Long): List<MemberRoleJpaEntity>

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        """
        UPDATE MemberRoleJpaEntity mr SET mr.checkedAt = :now, mr.updatedAt = :now
        WHERE mr.id = :id AND mr.checkedAt IS NULL
        """
    )
    fun markChecked(@Param("id") id: Long, @Param("now") now: LocalDateTime): Int
}
