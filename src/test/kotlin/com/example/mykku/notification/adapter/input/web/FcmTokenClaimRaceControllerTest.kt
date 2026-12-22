package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.LockWaits
import com.example.mykku.util.RowLockBlocker
import com.example.mykku.util.SqlShapes
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.tuple
import org.assertj.core.groups.Tuple
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName(
    "FCM 토큰 - 다른 회원의 token 행을 지울 때 token·회원 조건을 삭제 시점에 다시 보므로, 등록이 읽은 뒤 token을 바꾼 기기 " +
        "행은 남고 이미 지워진 행은 건너뛴다 (BUG-31 교차 리뷰)"
)
class FcmTokenClaimRaceControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private val lockWaits: LockWaits by lazy { LockWaits(jdbcTemplate) }

    private lateinit var owner: MemberJpaEntity

    private lateinit var claimer: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        lockWaits.requirePerformanceSchema()
        fillConnectionPool(POOL_CONNECTIONS)
        owner = createMember("claimowner")
        claimer = createMember("claimtaker")
    }

    @Test
    fun `다른 회원이 token을 가져가는 동안 그 token을 새 token으로 바꾸고 커밋한 기기 행은 지우지 않는다`() {
        val phone = insertToken(owner, "phone", SHARED)
        val tablet = insertToken(owner, "tablet", SHARED)

        val response = claimWhileBlocked("UPDATE fcm_token SET token = ? WHERE id = ?", ROTATED, tablet)

        assertThat(response.statusCode).isEqualTo(OK)
        assertThat(rowsOf(owner)).containsExactly(tuple(tablet, ROTATED))
        assertThat(rowsOf(claimer)).containsExactly(tuple(response.registeredId(), SHARED))
        assertThat(rowIds()).doesNotContain(phone)
    }

    @Test
    fun `다른 회원이 token을 가져가는 동안 그 회원이 기기 행을 지우고 커밋하면 이미 없는 행은 건너뛰고 200이다`() {
        val phone = insertToken(owner, "phone", SHARED)

        val response = claimWhileBlocked("DELETE FROM fcm_token WHERE id = ?", phone)

        assertThat(response.statusCode).isEqualTo(OK)
        assertThat(rowsOf(owner)).isEmpty()
        assertThat(rowsOf(claimer)).containsExactly(tuple(response.registeredId(), SHARED))
    }

    @Test
    fun `다른 회원의 token 행은 읽은 id마다 id·token·회원 조건 DELETE로 지운다(token 조건 일괄 DELETE는 틈 잠금을 잡는다)`() {
        insertToken(owner, "phone", SHARED)
        insertToken(owner, "tablet", SHARED)

        val sqls = SqlShapes.captureOnRequestThreads {
            assertThat(register(claimer, "laptop").statusCode).isEqualTo(OK)
        }

        assertThat(SqlShapes.writes(sqls).filter { it.startsWith("delete") }).hasSize(2).allSatisfy {
            assertThat(it).startsWith("delete ").contains(" from fcm_token ").contains(".id=? and ")
                .contains(".token=?").contains(".member_id<>?")
        }
    }

    private fun claimWhileBlocked(sql: String, vararg args: Any?): Response =
        RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.execute(sql, *args)
            val claim = CompletableFuture.supplyAsync { register(claimer, "claimer-phone") }
            lockWaits.awaitRowLockWaitsOrDone(1, claim)
            assertThat(claim.isDone).isFalse()
            blocker.commit()
            claim.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

    private fun register(member: MemberJpaEntity, deviceId: String): Response = RestAssured.given()
        .headers(createAuthHeaders(member.id)).contentType(ContentType.JSON)
        .body(mapOf("token" to SHARED, "deviceId" to deviceId, "deviceType" to "ANDROID"))
        .post("/api/v1/fcm-tokens")

    private fun Response.registeredId(): Long = jsonPath().getLong("data.id")

    private fun insertToken(member: MemberJpaEntity, deviceId: String, token: String): Long {
        jdbcTemplate.update(INSERT_TOKEN, member.id, token, deviceId)
        return jdbcTemplate.queryForObject(SELECT_ID, Long::class.java, member.id, deviceId)!!
    }

    private fun rowsOf(member: MemberJpaEntity): List<Tuple> =
        jdbcTemplate.query(SELECT_ROWS, { rs, _ -> tuple(rs.getLong("id"), rs.getString("token")) }, member.id)

    private fun rowIds(): List<Long> =
        jdbcTemplate.queryForList("SELECT id FROM fcm_token", Long::class.java).requireNoNulls()

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private companion object {
        const val OK = 200
        const val POOL_CONNECTIONS = 4
        const val TIMEOUT_SECONDS = 30L
        const val SHARED = "claimed-fcm-token"
        const val ROTATED = "rotated-fcm-token"
        const val INSERT_TOKEN = "INSERT INTO fcm_token (member_id, token, device_id, device_type, created_at, " +
            "updated_at) VALUES (?, ?, ?, 'ANDROID', NOW(6), NOW(6))"
        const val SELECT_ID = "SELECT id FROM fcm_token WHERE member_id = ? AND device_id = ?"
        const val SELECT_ROWS = "SELECT id, token FROM fcm_token WHERE member_id = ? ORDER BY id"
    }
}
