package com.example.mykku.common.adapter.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.achievement.application.port.output.MemberActivityCountRepository
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.role.application.port.output.MemberRoleRepository
import com.example.mykku.role.domain.vo.RoleId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.time.LocalDateTime

/**
 * 네이티브 쿼리 4개(member 2개, member_activity_count, member_role)가 쓰는 시각의 현재 동작 (MAINT-87 기준).
 * - 한 문장 안에서는 created_at·updated_at에 같은 값을 쓴다. 문장마다 새로 읽는지는 ClockControlledPersistenceTest가 본다.
 * - 값은 µs 이하이고, 테스트 JVM 시각과 같은 시간대다(창 ±1µs). 테스트 DB 세션 시간대는 +09:00, JVM은 KST다.
 * - 다시 부여(중복 키)하면 updated_at만 바뀌고 created_at은 남는다. 두 번째 saveIfAbsent는 false다.
 */
@DisplayName("네이티브 쿼리 시각 현재 동작 - 한 문장 안에서는 한 값, JVM 시각과 같은 시간대, 중복은 updated_at만 (MAINT-87)")
class NativeNowCurrentBehaviorTest : BaseRepositoryTest() {

    @Autowired private lateinit var memberRepository: MemberRepository
    @Autowired private lateinit var memberRoleRepository: MemberRoleRepository
    @Autowired private lateinit var memberActivityCountRepository: MemberActivityCountRepository
    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    private val timestampRow = RowMapper { rs, _ ->
        rs.getObject("created_at", LocalDateTime::class.java) to rs.getObject("updated_at", LocalDateTime::class.java)
    }

    @Test
    @DisplayName("member_role: 삽입은 created_at == updated_at이 JVM 시각 창 안이고, 다시 부여하면 false·updated_at만 앞으로 간다")
    fun `member_role 삽입과 중복`() {
        val member = createAndSaveMember(email = "nn_role@test.com", socialId = "nn_role")
        val roleId = RoleId(createAndSaveRole(name = "nn_role").id!!)

        val before = LocalDateTime.now()
        val first = memberRoleRepository.saveIfAbsent(member.id, roleId)
        val inserted = memberRoleTimes(member.id, roleId)
        val middle = LocalDateTime.now()
        val second = memberRoleRepository.saveIfAbsent(member.id, roleId)
        val after = LocalDateTime.now()
        val updated = memberRoleTimes(member.id, roleId)

        assertThat(first).isTrue()
        assertThat(second).isFalse()
        assertInsertWithin(inserted, before, middle)
        assertThat(updated.first).isEqualTo(inserted.first)
        assertWithin(updated.second, middle, after)
        assertThat(updated.second).isAfter(inserted.second)
    }

    @Test
    @DisplayName("member_role: 칭호를 차례로 여러 개 부여하면 행마다 created_at == updated_at이 호출 창 안에 남는다")
    fun `member_role 여러 칭호`() {
        val member = createAndSaveMember(email = "nn_roles@test.com", socialId = "nn_roles")
        val roleIds = (1..3).map { RoleId(createAndSaveRole(name = "nn_roles_$it").id!!) }

        // 실제 시계는 서로 다른 값을 보장하지 않는다. 문장마다 새로 읽는지는 ClockControlledPersistenceTest가 본다.
        roleIds.forEach {
            val before = LocalDateTime.now()
            memberRoleRepository.saveIfAbsent(member.id, it)
            assertInsertWithin(memberRoleTimes(member.id, it), before, LocalDateTime.now())
        }
    }

    @Test
    @DisplayName("member_activity_count: 처음 집계는 created_at == updated_at이 창 안이고, 다시 집계하면 updated_at만 앞으로 간다")
    fun `member_activity_count 삽입과 증가`() {
        val member = createAndSaveMember(email = "nn_count@test.com", socialId = "nn_count")

        val before = LocalDateTime.now()
        memberActivityCountRepository.incrementAndGet(member.id, ActivityType.entries[0])
        val inserted = activityTimes(member.id)
        val middle = LocalDateTime.now()
        val count = memberActivityCountRepository.incrementAndGet(member.id, ActivityType.entries[0])
        val after = LocalDateTime.now()
        val updated = activityTimes(member.id)

        assertThat(count).isEqualTo(2L)
        assertInsertWithin(inserted, before, middle)
        assertThat(updated.first).isEqualTo(inserted.first)
        assertWithin(updated.second, middle, after)
        assertThat(updated.second).isAfter(inserted.second)
    }

    @Test
    @DisplayName("member: assignRole·assignRoleIfAbsent는 updated_at을 JVM 시각 창 안으로 바꾸고, 이미 칭호가 있으면 바꾸지 않는다")
    fun `member 칭호 지정`() {
        val member = createAndSaveMember(email = "nn_member@test.com", socialId = "nn_member")
        val roleA = createAndSaveRole(name = "nn_member_a").id!!
        val roleB = createAndSaveRole(name = "nn_member_b").id!!
        jdbcTemplate.update("UPDATE member SET updated_at = ? WHERE id = ?", SEEDED, member.id)

        val before = LocalDateTime.now()
        val acquired = memberRepository.assignRoleIfAbsent(MemberPk.of(member.id), roleA)
        val afterIfAbsent = LocalDateTime.now()
        val ifAbsentAt = memberUpdatedAt(member.id)
        val again = memberRepository.assignRoleIfAbsent(MemberPk.of(member.id), roleB)
        val unchangedAt = memberUpdatedAt(member.id)
        val middle = LocalDateTime.now()
        memberRepository.assignRole(MemberPk.of(member.id), roleB)
        val after = LocalDateTime.now()

        assertThat(acquired).isTrue()
        assertWithin(ifAbsentAt, before, afterIfAbsent)
        assertThat(again).isFalse()
        assertThat(unchangedAt).isEqualTo(ifAbsentAt)
        assertWithin(memberUpdatedAt(member.id), middle, after)
    }

    private fun assertInsertWithin(times: Pair<LocalDateTime, LocalDateTime>, from: LocalDateTime, to: LocalDateTime) {
        assertThat(times.first).isEqualTo(times.second)
        assertWithin(times.first, from, to)
    }

    // DATETIME(6)는 µs 이하로 남는다. 반올림·절삭 차이는 창 양끝을 1µs씩 넓혀 흡수한다.
    private fun assertWithin(stored: LocalDateTime, from: LocalDateTime, to: LocalDateTime) {
        assertThat(stored.nano % 1_000).isZero()
        assertThat(stored).isBetween(from.minusNanos(1_000), to.plusNanos(1_000))
    }

    private fun memberRoleTimes(memberId: Long, roleId: RoleId): Pair<LocalDateTime, LocalDateTime> =
        jdbcTemplate.queryForObject(
            "SELECT created_at, updated_at FROM member_role WHERE member_id = ? AND role_id = ?",
            timestampRow, memberId, roleId.value
        )!!

    private fun activityTimes(memberId: Long): Pair<LocalDateTime, LocalDateTime> =
        jdbcTemplate.queryForObject(
            "SELECT created_at, updated_at FROM member_activity_count WHERE member_id = ? AND activity_type = ?",
            timestampRow, memberId, ActivityType.entries[0].name
        )!!

    private fun memberUpdatedAt(memberId: Long): LocalDateTime =
        jdbcTemplate.queryForObject("SELECT updated_at FROM member WHERE id = ?", LocalDateTime::class.java, memberId)!!

    private companion object {
        val SEEDED: LocalDateTime = LocalDateTime.of(2020, 1, 1, 0, 0)
    }
}
