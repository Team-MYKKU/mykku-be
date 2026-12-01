package com.example.mykku.member.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.tuple
import org.assertj.core.groups.Tuple
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Connection
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("아이디 설정·변경 동시 요청 통합 테스트 - 현재 동작")
class MemberIdConcurrentRequestControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    @BeforeEach
    fun requirePerformanceSchema() {
        val performanceSchema = jdbcTemplate.queryForObject("SELECT @@performance_schema", Int::class.java)
        assertThat(performanceSchema).withFailMessage(PERFORMANCE_SCHEMA_REQUIRED, performanceSchema).isEqualTo(1)
    }

    @Test
    @DisplayName("현재 동작 - 다른 두 회원이 같은 아이디로 프로필 설정을 보내 저장이 겹치면 200 한 건·409 C302 한 건이고 아이디는 한 회원만 갖는다 (BUG-43)")
    fun `setupProfile - 현재 동작 - 다른 두 회원이 같은 아이디 설정을 겹쳐 보내면 한 건은 200이고 다른 한 건은 409 C302다`() {
        createAndSaveMember(memberId = "racedecoy", email = "racedecoy@example.com", socialId = "racedecoy")
        val first = createMember(null, "racefirst")
        val second = createMember(null, "racesecond")
        val nicknames = mapOf(first.id to "레이스하나", second.id to "레이스둘")
        val members = listOf(first, second)

        val responses = raceBehindMemberLocks(members, members.map { { setupProfile(it, nicknames.getValue(it.id)) } })

        val (winner, loser) = winnerAndLoser(members, assertOneOkAndOneConflict(responses, "프로필 설정이 완료되었습니다"))
        assertThat(memberRows(first, second)).containsExactlyInAnyOrder(
            tuple(winner.id, RACE_ID, nicknames.getValue(winner.id)),
            tuple(loser.id, null, ORIGINAL_NICKNAME)
        )
    }

    @Test
    @DisplayName("현재 동작 - 다른 두 회원이 같은 새 아이디로 아이디 변경을 보내 저장이 겹치면 200 한 건·409 C302 한 건이고 진 회원 아이디는 그대로다 (BUG-43)")
    fun `changeMemberId - 현재 동작 - 다른 두 회원이 같은 새 아이디 변경을 겹쳐 보내면 한 건은 200이고 다른 한 건은 409 C302다`() {
        createAndSaveMember(memberId = "racedecoy", email = "racedecoy@example.com", socialId = "racedecoy")
        val first = createMember("raceoldone", "raceoldone")
        val second = createMember("raceoldtwo", "raceoldtwo")
        val members = listOf(first, second)

        val responses = raceBehindMemberLocks(members, members.map { { changeMemberId(it) } })

        val (winner, loser) = winnerAndLoser(members, assertOneOkAndOneConflict(responses, "아이디가 변경되었습니다"))
        assertThat(memberRows(first, second)).containsExactlyInAnyOrder(
            tuple(winner.id, RACE_ID, ORIGINAL_NICKNAME),
            tuple(loser.id, loser.memberId, ORIGINAL_NICKNAME)
        )
    }

    private fun raceBehindMemberLocks(
        members: List<MemberJpaEntity>,
        requests: List<() -> ExtractableResponse<Response>>
    ): List<ExtractableResponse<Response>> {
        fillConnectionPool(requests.size + 2)
        val executor = Executors.newFixedThreadPool(requests.size)
        try {
            dataSource.connection.use { lockHolder ->
                lockMemberRows(lockHolder, members.map { it.id })
                val futures = requests.map { executor.submit(Callable(it)) }
                awaitWaitingMemberLocks(requests.size)
                lockHolder.commit()
                return futures.map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
            }
        } finally {
            executor.shutdownNow()
            executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }
    }

    private fun lockMemberRows(connection: Connection, memberPks: List<Long>) {
        connection.autoCommit = false
        memberPks.forEach { memberPk ->
            connection.prepareStatement("SELECT id FROM member WHERE id = ? FOR UPDATE").use { statement ->
                statement.setLong(1, memberPk)
                statement.executeQuery().close()
            }
        }
    }

    private fun awaitWaitingMemberLocks(count: Int) {
        await().atMost(Duration.ofSeconds(TIMEOUT_SECONDS)).until { waitingMemberLockCount() >= count }
    }

    private fun waitingMemberLockCount(): Int =
        jdbcTemplate.queryForObject(WAITING_MEMBER_LOCKS_QUERY, Int::class.java) ?: 0

    private fun setupProfile(member: MemberJpaEntity, nickname: String): ExtractableResponse<Response> =
        send(member, HttpMethod.POST, SETUP_PROFILE_PATH, mapOf(MEMBER_ID to RACE_ID, "nickname" to nickname))

    private fun changeMemberId(member: MemberJpaEntity): ExtractableResponse<Response> =
        send(member, HttpMethod.PATCH, CHANGE_MEMBER_ID_PATH, mapOf(MEMBER_ID to RACE_ID))

    private fun send(
        member: MemberJpaEntity,
        method: HttpMethod,
        path: String,
        body: Map<String, String>
    ): ExtractableResponse<Response> =
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .request(method.name(), path)
            .then()
            .extract()

    private fun winnerAndLoser(members: List<MemberJpaEntity>, winnerIndex: Int): List<MemberJpaEntity> =
        listOf(members[winnerIndex], members[members.size - 1 - winnerIndex])

    private fun assertOneOkAndOneConflict(responses: List<ExtractableResponse<Response>>, okMessage: String): Int {
        assertThat(responses.map { it.statusCode() }).containsExactlyInAnyOrder(200, 409)
        val conflict = responses.single { it.statusCode() == 409 }
        assertThat(conflict.path<String>("code")).isEqualTo(CommonErrorCode.DATA_INTEGRITY_VIOLATION.code)
        assertThat(conflict.path<String>("message")).isEqualTo(CommonErrorCode.DATA_INTEGRITY_VIOLATION.message)
        val winnerIndex = responses.indexOfFirst { it.statusCode() == 200 }
        assertThat(responses[winnerIndex].path<String>("message")).isEqualTo(okMessage)
        assertThat(responses[winnerIndex].path<String>("data.memberId")).isEqualTo(RACE_ID)
        return winnerIndex
    }

    private fun memberRows(vararg members: MemberJpaEntity): List<Tuple> =
        members.map { member ->
            jdbcTemplate.queryForObject(SELECT_MEMBER, { rs, _ ->
                tuple(rs.getLong("id"), rs.getString("member_id"), rs.getString("nickname"))
            }, member.id)!!
        }

    private fun createMember(memberId: String?, socialId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$socialId@example.com", socialId = socialId)

    private companion object {
        const val TIMEOUT_SECONDS = 30L
        const val RACE_ID = "raceid"
        const val MEMBER_ID = "memberId"
        const val SETUP_PROFILE_PATH = "/api/v1/members/setup-profile"
        const val CHANGE_MEMBER_ID_PATH = "/api/v1/members/me/member-id"
        const val ORIGINAL_NICKNAME = "테스트유저"
        const val SELECT_MEMBER = "SELECT id, member_id, nickname FROM member WHERE id = ?"
        const val WAITING_MEMBER_LOCKS_QUERY = "SELECT COUNT(*) FROM performance_schema.data_locks " +
            "WHERE OBJECT_SCHEMA = DATABASE() AND OBJECT_NAME = 'member' AND LOCK_STATUS = 'WAITING'"
        const val PERFORMANCE_SCHEMA_REQUIRED = "MySQL performance_schema가 꺼져 있다(@@performance_schema = %s). " +
            "이 테스트는 performance_schema.data_locks에서 회원 행 잠금 대기 수를 읽으므로 performance_schema를 켠 MySQL에서 돌려야 한다"
    }
}
