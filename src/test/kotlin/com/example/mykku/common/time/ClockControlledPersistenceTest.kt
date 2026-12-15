package com.example.mykku.common.time

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.achievement.application.port.output.MemberActivityCountRepository
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.fannote.application.port.output.FanNoteRepository
import com.example.mykku.fannote.domain.entity.FanNote
import com.example.mykku.fannote.domain.vo.FanNoteId
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.role.application.port.output.MemberRoleRepository
import com.example.mykku.role.domain.entity.MemberRole
import com.example.mykku.role.domain.vo.RoleId
import com.example.mykku.util.MutableClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.convention.TestBean
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Clock 빈을 고정한 컨텍스트에서, JPA 감사와 어댑터가 쓰는 시각이 그 Clock에서 나오는지 본다.
 * 각 단언은 시계 값과 바이트까지 같은지(µs) 확인한다.
 */
@DisplayName("Clock 빈을 읽는 저장 경로 테스트(시계 고정)")
class ClockControlledPersistenceTest : BaseRepositoryTest() {

    @TestBean(name = "clock", methodName = "testClock")
    private lateinit var clock: Clock

    @Autowired private lateinit var fanNoteRepository: FanNoteRepository
    @Autowired private lateinit var feedRepository: FeedRepository
    @Autowired private lateinit var memberRepository: MemberRepository
    @Autowired private lateinit var memberRoleRepository: MemberRoleRepository
    @Autowired private lateinit var memberActivityCountRepository: MemberActivityCountRepository
    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    @AfterEach
    fun resetClock() {
        CLOCK.reset()
    }

    @Test
    @DisplayName("감사 시각: 삽입은 created_at·updated_at 모두 시계 값이고, 수정은 updated_at만 새 시계 값이다")
    fun `감사 시각은 Clock에서 나온다`() {
        CLOCK.set(T1)
        val id = fanNoteRepository.save(FanNote.create("제목", null, null, LocalDate.of(2026, 1, 1), null)).id.value
        flushAndClear()
        assertThat(timestamps("fan_note", id)).isEqualTo(T1 to T1)

        CLOCK.set(T2)
        val saved = fanNoteRepository.findById(FanNoteId(id))!!
        fanNoteRepository.save(saved.updateInfo("새 제목", null, null, LocalDate.of(2026, 1, 1), null))
        flushAndClear()

        assertThat(timestamps("fan_note", id)).isEqualTo(T1 to T2)
    }

    @Test
    @DisplayName("인기 피드 기간: 시계 기준 정확히 7일 전 글은 들어가고 1µs 더 오래된 글은 빠진다(createdAt >= since)")
    fun `인기 피드 7일 경계`() {
        val board = createAndSaveBoard()
        val member = createAndSaveMember()
        val onBoundary = feedRepository.save(Feed.create("경계", "내용", board.id!!, member.id), board.id!!, member.id)
        val beyond = feedRepository.save(Feed.create("바깥", "내용", board.id!!, member.id), board.id!!, member.id)
        flushAndClear()
        jdbcTemplate.update("UPDATE feed SET created_at = ? WHERE id = ?", T1.minusDays(7), onBoundary.id!!.value)
        jdbcTemplate.update(
            "UPDATE feed SET created_at = ? WHERE id = ?",
            T1.minusDays(7).minusNanos(1_000),
            beyond.id!!.value
        )
        CLOCK.set(T1)

        val result = feedRepository.findPopularFeedsByBoardId(board.id!!, 5, 7)

        assertThat(result.map { it.id!!.value }).containsExactly(onBoundary.id!!.value)
    }

    @Test
    @DisplayName("비밀번호 변경의 updated_at은 시계 값이다")
    fun `비밀번호 변경 시각`() {
        val member = createAndSaveMember()
        flushAndClear()
        CLOCK.set(T2)

        memberRepository.updatePassword(MemberPk(member.id), "encoded")

        val updatedAt = jdbcTemplate.queryForObject(
            "SELECT updated_at FROM member WHERE id = ?", LocalDateTime::class.java, member.id
        )
        assertThat(updatedAt).isEqualTo(T2)
    }

    @Test
    @DisplayName("칭호 확인 처리의 checked_at·updated_at은 시계 값이다")
    fun `칭호 확인 시각`() {
        val role = createAndSaveRole(name = "clock_role", description = "시계")
        val member = createAndSaveMember()
        CLOCK.set(T1)
        val saved = memberRoleRepository.save(MemberRole.create(memberId = member.id, roleId = RoleId(role.id!!)))
        flushAndClear()
        CLOCK.set(T2)

        memberRoleRepository.markChecked(saved.id)

        val row = jdbcTemplate.queryForMap(
            "SELECT checked_at, updated_at FROM member_role WHERE id = ?",
            saved.id.value
        )
        assertThat(row["checked_at"]).isEqualTo(T2)
        assertThat(row["updated_at"]).isEqualTo(T2)
    }

    @Test
    @DisplayName("칭호 부여 네이티브 쿼리(member_role): 삽입은 두 컬럼 모두 시계 값, 시계가 흐른 뒤 다시 부여하면 false·updated_at만 새 값이다")
    fun `member_role 네이티브 시각`() {
        val roleId = RoleId(createAndSaveRole(name = "native_role", description = "시계").id!!)
        val member = createAndSaveMember()
        CLOCK.set(T1)

        val first = memberRoleRepository.saveIfAbsent(member.id, roleId)
        CLOCK.set(T2)
        val second = memberRoleRepository.saveIfAbsent(member.id, roleId)

        assertThat(first).isTrue()
        assertThat(second).isFalse()
        assertThat(memberRoleTimes(member.id, roleId)).isEqualTo(T1 to T2)
    }

    @Test
    @DisplayName("같은 시계 값으로 다시 부여해도 saveIfAbsent는 false다. updated_at은 이전 값 + 1µs로 바뀐다")
    fun `member_role 같은 시각 중복`() {
        val roleId = RoleId(createAndSaveRole(name = "native_same", description = "시계").id!!)
        val member = createAndSaveMember()
        CLOCK.set(T1)

        val first = memberRoleRepository.saveIfAbsent(member.id, roleId)
        val second = memberRoleRepository.saveIfAbsent(member.id, roleId)

        // Connector/J 기본(useAffectedRows=false)은 값이 그대로인 중복 행도 1로 센다. 쿼리가 updated_at을
        // 반드시 바꾸므로 중복은 2가 되어 새 획득과 갈린다.
        assertThat(first).isTrue()
        assertThat(second).isFalse()
        assertThat(memberRoleTimes(member.id, roleId)).isEqualTo(T1 to T1.plusNanos(1_000))
    }

    @Test
    @DisplayName("시계가 뒤로 가도 다시 부여는 false이고 updated_at은 줄어들지 않는다")
    fun `member_role 시계 역행 중복`() {
        val roleId = RoleId(createAndSaveRole(name = "native_back", description = "시계").id!!)
        val member = createAndSaveMember()
        CLOCK.set(T2)
        memberRoleRepository.saveIfAbsent(member.id, roleId)
        CLOCK.set(T1)

        val second = memberRoleRepository.saveIfAbsent(member.id, roleId)

        assertThat(second).isFalse()
        assertThat(memberRoleTimes(member.id, roleId)).isEqualTo(T2 to T2.plusNanos(1_000))
    }

    @Test
    @DisplayName("칭호 여러 개 부여: 문장마다 시계를 새로 읽어 진행하는 시계의 서로 다른 값이 남는다")
    fun `member_role 문장마다 새 시각`() {
        val roleIds = (1..3).map { RoleId(createAndSaveRole(name = "native_roles_$it", description = "시계").id!!) }
        val member = createAndSaveMember()
        CLOCK.set(T1)

        roleIds.forEach {
            memberRoleRepository.saveIfAbsent(member.id, it)
            CLOCK.advance(Duration.ofNanos(1_000))
        }

        assertThat(roleIds.map { memberRoleTimes(member.id, it).first })
            .containsExactly(T1, T1.plusNanos(1_000), T1.plusNanos(2_000))
    }

    @Test
    @DisplayName("활동 집계 네이티브 쿼리(member_activity_count): 삽입은 두 컬럼 모두 시계 값, 다시 집계하면 updated_at만 새 값이다")
    fun `member_activity_count 네이티브 시각`() {
        val member = createAndSaveMember()
        val type = ActivityType.entries[0]
        CLOCK.set(T1)

        memberActivityCountRepository.incrementAndGet(member.id, type)
        CLOCK.set(T2)
        val count = memberActivityCountRepository.incrementAndGet(member.id, type)

        assertThat(count).isEqualTo(2L)
        val times = jdbcTemplate.queryForObject(
            "SELECT created_at, updated_at FROM member_activity_count WHERE member_id = ? AND activity_type = ?",
            { rs, _ -> rs.getObject(1, LocalDateTime::class.java) to rs.getObject(2, LocalDateTime::class.java) },
            member.id, type.name
        )
        assertThat(times).isEqualTo(T1 to T2)
    }

    @Test
    @DisplayName("회원 칭호 지정 네이티브 쿼리(member): assignRoleIfAbsent·assignRole의 updated_at은 그때의 시계 값이다")
    fun `member 네이티브 시각`() {
        val roleA = createAndSaveRole(name = "native_member_a", description = "시계").id!!
        val roleB = createAndSaveRole(name = "native_member_b", description = "시계").id!!
        val member = createAndSaveMember()
        CLOCK.set(T1)

        memberRepository.assignRoleIfAbsent(MemberPk(member.id), roleA)
        val ifAbsentAt = memberUpdatedAt(member.id)
        CLOCK.set(T2)
        memberRepository.assignRole(MemberPk(member.id), roleB)

        assertThat(ifAbsentAt).isEqualTo(T1)
        assertThat(memberUpdatedAt(member.id)).isEqualTo(T2)
    }

    private fun memberRoleTimes(memberId: Long, roleId: RoleId): Pair<LocalDateTime, LocalDateTime> =
        jdbcTemplate.queryForObject(
            "SELECT created_at, updated_at FROM member_role WHERE member_id = ? AND role_id = ?",
            { rs, _ -> rs.getObject(1, LocalDateTime::class.java) to rs.getObject(2, LocalDateTime::class.java) },
            memberId, roleId.value
        )!!

    private fun memberUpdatedAt(memberId: Long): LocalDateTime =
        jdbcTemplate.queryForObject("SELECT updated_at FROM member WHERE id = ?", LocalDateTime::class.java, memberId)!!

    private fun timestamps(table: String, id: Long): Pair<LocalDateTime, LocalDateTime> =
        jdbcTemplate.queryForObject("SELECT created_at, updated_at FROM $table WHERE id = ?", { rs, _ ->
            val createdAt = rs.getObject("created_at", LocalDateTime::class.java)
            createdAt to rs.getObject("updated_at", LocalDateTime::class.java)
        }, id)!!

    companion object {
        private val CLOCK = MutableClock()
        private val T1: LocalDateTime = LocalDateTime.of(2030, 3, 4, 5, 6, 7, 123_456_000)
        private val T2: LocalDateTime = LocalDateTime.of(2030, 3, 5, 8, 9, 10, 654_321_000)

        @JvmStatic
        fun testClock(): Clock = CLOCK
    }
}
