package com.example.mykku.block.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Connection
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("차단 등록 동시 요청 통합 테스트 - 현재 동작")
class BlockConcurrentRequestControllerTest : BaseControllerTest() {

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
    @DisplayName("현재 동작 - 같은 사용자 차단 요청 두 건이 중복 확인을 지난 뒤 저장이 겹치면 201 한 건·409 C302 한 건이고 행은 하나다 (BUG-43)")
    fun `blockMember - 현재 동작 - 같은 차단 요청 두 건의 저장이 겹치면 한 건은 201이고 다른 한 건은 409 C302이며 행은 하나다`() {
        val stage = prepareStage()
        jdbcTemplate.update(INSERT_MEMBER_BLOCK, stage.decoy.id, stage.target.id)
        val request = { postBlock(stage.blocker, "/api/v1/blocks/members", "memberId", stage.target.memberId!!) }

        val responses = raceBehindBlockerLock(stage.blocker, listOf(request, request))

        val created = assertOneCreatedAndOneConflict(responses, "사용자를 차단했습니다.")
        assertThat(created.path<String>("data.blockedMemberId")).isEqualTo(stage.target.memberId)
        assertThat(blockIdsOf(stage.blocker)).containsExactly(created.jsonPath().getLong("data.id"))
    }

    @Test
    @DisplayName("현재 동작 - 같은 키워드 차단 요청 두 건이 중복 확인을 지난 뒤 저장이 겹치면 201 한 건·409 C302 한 건이고 행은 하나다 (BUG-43)")
    fun `blockKeyword - 현재 동작 - 같은 키워드 요청 두 건의 저장이 겹치면 한 건은 201이고 다른 한 건은 409 C302이며 행은 하나다`() {
        val stage = prepareStage()
        insertKeywords(stage.decoy, listOf(RACE_KEYWORD))
        val request = { postBlock(stage.blocker, "/api/v1/blocks/keywords", "keyword", RACE_KEYWORD) }

        val responses = raceBehindBlockerLock(stage.blocker, listOf(request, request))

        val created = assertOneCreatedAndOneConflict(responses, "키워드를 차단했습니다.")
        assertThat(created.path<String>("data.keyword")).isEqualTo(RACE_KEYWORD)
        assertThat(keywordsOf(stage.blocker)).containsExactly(RACE_KEYWORD)
    }

    @Test
    @DisplayName("현재 동작 - 키워드 99개인 회원의 서로 다른 키워드 차단 두 건이 개수 확인을 지난 뒤 저장이 겹치면 둘 다 201이고 101개다 (BUG-43)")
    fun `blockKeyword - 현재 동작 - 키워드 99개에서 서로 다른 키워드 두 건의 저장이 겹치면 둘 다 201이고 101개가 저장된다`() {
        val stage = prepareStage()
        insertKeywords(stage.decoy, (1..5).map { "decoy$it" })
        insertKeywords(stage.blocker, (1..99).map { "owned$it" })
        val requests = listOf("raceone", "racetwo")
            .map { keyword -> { postBlock(stage.blocker, "/api/v1/blocks/keywords", "keyword", keyword) } }

        val responses = raceBehindBlockerLock(stage.blocker, requests)

        assertThat(responses.map { it.statusCode() }).containsExactly(201, 201)
        assertThat(responses.map { it.path<String>("data.keyword") }).containsExactly("raceone", "racetwo")
        assertThat(keywordsOf(stage.blocker)).hasSize(101).contains("raceone", "racetwo")
        assertThat(keywordsOf(stage.decoy)).hasSize(5)
    }

    private fun prepareStage(): Stage {
        val decoy = createMember("blockracedecoy")
        val blocker = createMember("blockraceblocker")
        val target = createMember("blockracetarget")
        return Stage(decoy, blocker, target)
    }

    private fun raceBehindBlockerLock(
        blocker: MemberJpaEntity,
        requests: List<() -> ExtractableResponse<Response>>
    ): List<ExtractableResponse<Response>> {
        fillConnectionPool(requests.size + 2)
        val executor = Executors.newFixedThreadPool(requests.size)
        try {
            dataSource.connection.use { lockHolder ->
                lockMemberRow(lockHolder, blocker.id)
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

    private fun lockMemberRow(connection: Connection, memberPk: Long) {
        connection.autoCommit = false
        connection.prepareStatement("SELECT id FROM member WHERE id = ? FOR UPDATE").use { statement ->
            statement.setLong(1, memberPk)
            statement.executeQuery().close()
        }
    }

    private fun awaitWaitingMemberLocks(count: Int) {
        await().atMost(Duration.ofSeconds(TIMEOUT_SECONDS)).until { waitingMemberLockCount() >= count }
    }

    private fun waitingMemberLockCount(): Int =
        jdbcTemplate.queryForObject(WAITING_MEMBER_LOCKS_QUERY, Int::class.java) ?: 0

    private fun postBlock(
        blocker: MemberJpaEntity,
        path: String,
        field: String,
        value: String
    ): ExtractableResponse<Response> =
        RestAssured.given()
            .header("Authorization", getBearerToken(blocker.id))
            .contentType(ContentType.JSON)
            .body(mapOf(field to value))
            .`when`()
            .post(path)
            .then()
            .extract()

    private fun assertOneCreatedAndOneConflict(
        responses: List<ExtractableResponse<Response>>,
        createdMessage: String
    ): ExtractableResponse<Response> {
        assertThat(responses.map { it.statusCode() }).containsExactlyInAnyOrder(201, 409)
        val conflict = responses.single { it.statusCode() == 409 }
        assertThat(conflict.path<String>("code")).isEqualTo(CommonErrorCode.DATA_INTEGRITY_VIOLATION.code)
        assertThat(conflict.path<String>("message")).isEqualTo(CommonErrorCode.DATA_INTEGRITY_VIOLATION.message)
        val created = responses.single { it.statusCode() == 201 }
        assertThat(created.path<String>("message")).isEqualTo(createdMessage)
        return created
    }

    private fun insertKeywords(member: MemberJpaEntity, keywords: List<String>) {
        jdbcTemplate.batchUpdate(INSERT_KEYWORD_BLOCK, keywords.map { arrayOf<Any>(member.id, it) })
    }

    private fun blockIdsOf(blocker: MemberJpaEntity): List<Long> =
        jdbcTemplate.queryForList("SELECT id FROM member_block WHERE blocker_id = ?", Long::class.java, blocker.id)
            .requireNoNulls()

    private fun keywordsOf(member: MemberJpaEntity): List<String> =
        jdbcTemplate.queryForList(SELECT_KEYWORDS, String::class.java, member.id).requireNoNulls()

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private data class Stage(val decoy: MemberJpaEntity, val blocker: MemberJpaEntity, val target: MemberJpaEntity)

    private companion object {
        const val TIMEOUT_SECONDS = 30L
        const val RACE_KEYWORD = "spoiler"
        const val INSERT_MEMBER_BLOCK =
            "INSERT INTO member_block (blocker_id, blocked_id, created_at, updated_at) VALUES (?, ?, NOW(), NOW())"
        const val SELECT_KEYWORDS = "SELECT keyword FROM keyword_block WHERE member_id = ?"
        const val INSERT_KEYWORD_BLOCK =
            "INSERT INTO keyword_block (member_id, keyword, created_at, updated_at) VALUES (?, ?, NOW(), NOW())"
        const val WAITING_MEMBER_LOCKS_QUERY = "SELECT COUNT(*) FROM performance_schema.data_locks " +
            "WHERE OBJECT_SCHEMA = DATABASE() AND OBJECT_NAME = 'member' AND LOCK_STATUS = 'WAITING'"
        const val PERFORMANCE_SCHEMA_REQUIRED = "MySQL performance_schema가 꺼져 있다(@@performance_schema = %s). " +
            "이 테스트는 performance_schema.data_locks에서 회원 행 잠금 대기 수를 읽으므로 performance_schema를 켠 MySQL에서 돌려야 한다"
    }
}
